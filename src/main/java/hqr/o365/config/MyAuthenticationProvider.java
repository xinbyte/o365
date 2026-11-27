package hqr.o365.config;

import java.util.Collection;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

import hqr.o365.dao.TaMasterCdRepo;
import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaMasterCd;
import hqr.o365.domain.TaUser;
import hqr.o365.service.SendLoginMsgToWx;
import hqr.o365.service.TaUserDetailsService;
import hqr.o365.service.WxLoginApprovalService;

@Component
public class MyAuthenticationProvider implements AuthenticationProvider {
    @Autowired
    private TaUserDetailsService userDetailsService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private TaMasterCdRepo tmc;

    @Autowired
    private TaUserRepo userRepo;

    @Autowired
    private SendLoginMsgToWx send;

    @Autowired
    private WxLoginApprovalService approvalService;

    @Autowired
    private SecretCryptoService crypto;

    @Autowired
    private SecretMigrationRunner migrationRunner;

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String userName = authentication.getName();
        String password = (String) authentication.getCredentials();
        if (userName == null || userName.trim().isEmpty() || password == null || password.isEmpty()) {
            throw new BadCredentialsException("用户名或密码不能为空");
        }
        String remoteIP = "UnKnown";
        try {
            WebAuthenticationDetails webDtls = (WebAuthenticationDetails) authentication.getDetails();
            if (webDtls != null && webDtls.getRemoteAddress() != null) {
                remoteIP = webDtls.getRemoteAddress();
            }
        } catch (Exception ignored) {
        }

        UserDetails userInfo = userDetailsService.loadUserByUsername(userName);
        if (userInfo == null) {
            throw new BadCredentialsException("用户名或密码不正确");
        }
        if (!userInfo.isEnabled()) {
            throw new DisabledException("账户已禁用");
        }
        String storedPassword = userInfo.getPassword();
        if (storedPassword == null || storedPassword.isEmpty()) {
            throw new BadCredentialsException("用户名或密码不正确");
        }
        boolean flag = storedPassword.startsWith("$2")
                ? passwordEncoder.matches(password, storedPassword)
                : passwordEncoder.matches(password, passwordEncoder.encode(storedPassword));
        if (!flag) {
            throw new BadCredentialsException("用户名或密码不正确");
        }

        TaUser dbUser = userRepo.findByUserId(userName);
        if (dbUser != null && !storedPassword.startsWith("$2")) {
            dbUser.setPasswd(passwordEncoder.encode(password));
            userRepo.save(dbUser);
        }

        String wrappedDek = dbUser == null ? null : dbUser.getWrappedDek();
        boolean isAdmin = dbUser != null && (dbUser.getRole() == null || dbUser.getRole().trim().isEmpty()
                || "ADMIN".equalsIgnoreCase(dbUser.getRole().trim()));

        // Pre-validate DEK unwrap / initialization eligibility BEFORE WeChat 2FA,
        // without publishing activeDek into memory or mutating DB state yet.
        if (isAdmin && wrappedDek != null && !wrappedDek.isEmpty() && !crypto.isUnlocked()) {
            try {
                crypto.verifyWrappedDek(wrappedDek, password);
            } catch (RuntimeException ex) {
                throw new BadCredentialsException("无法解锁加密数据，请联系系统管理员");
            }
        } else if (isAdmin && (wrappedDek == null || wrappedDek.isEmpty()) && !crypto.isUnlocked()) {
            if (userRepo.countWrappedDek() > 0) {
                throw new BadCredentialsException("加密密钥已由其他管理员初始化，请先使用已包裹密钥的管理员登录");
            }
            if (migrationRunner.hasEncryptedData()) {
                throw new BadCredentialsException("检测到已加密数据但缺少可用的管理员密钥，请恢复数据库备份");
            }
        }

        Optional<TaMasterCd> opt1 = tmc.findById("WX_CALLBACK_IND");
        if (opt1.isPresent() && "Y".equals(opt1.get().getCd())) {
            if (!send.hasApprovers()) {
                throw new BadCredentialsException("微信登录审批未配置审批人，登录已拒绝");
            }
            WxLoginApprovalService.PendingApproval challenge;
            try {
                challenge = approvalService.createChallenge(userName, remoteIP);
            } catch (IllegalStateException ex) {
                throw new BadCredentialsException("当前待审批登录请求过多，请稍后再试");
            }
            boolean pushed = send.sendMsg(userName, remoteIP, challenge.getCode(), wrappedDek, password);
            if (!pushed) {
                approvalService.resolveReply("N " + challenge.getCode());
                throw new BadCredentialsException("微信登录审批推送失败");
            }
            boolean isAllow = approvalService.awaitDecision(challenge, 60);
            if (!isAllow) {
                throw new BadCredentialsException("登录未获得批准");
            }
        }

        // Only unlock the global vault and persist wrappedDek AFTER 2FA succeeds.
        if (isAdmin) {
            boolean wasUnlocked = crypto.isUnlocked();
            if (wrappedDek != null && !wrappedDek.isEmpty()) {
                if (!crypto.isUnlocked()) {
                    try {
                        crypto.unlockWithPassword(wrappedDek, password);
                    } catch (RuntimeException ex) {
                        throw new BadCredentialsException("无法解锁加密数据，请联系系统管理员");
                    }
                    migrateAfterUnlock(wasUnlocked);
                }
            } else {
                if (!crypto.isUnlocked()) {
                    synchronized (crypto) {
                        if (!crypto.isUnlocked()) {
                            if (userRepo.countWrappedDek() > 0) {
                                throw new BadCredentialsException("加密密钥已由其他管理员初始化，请先使用已包裹密钥的管理员登录");
                            }
                            if (migrationRunner.hasEncryptedData()) {
                                throw new BadCredentialsException("检测到已加密数据但缺少可用的管理员密钥，请恢复数据库备份");
                            }
                            dbUser.setWrappedDek(crypto.initializeAndWrap(password));
                            userRepo.save(dbUser);
                            migrateAfterUnlock(wasUnlocked);
                        }
                    }
                } else {
                    dbUser.setWrappedDek(crypto.wrapCurrentDek(password));
                    userRepo.save(dbUser);
                }
            }
        }

        Collection<? extends GrantedAuthority> authorities = userInfo.getAuthorities();
        // Never retain the plaintext password inside the authenticated SecurityContext/session.
        return new UsernamePasswordAuthenticationToken(userInfo, null, authorities);
    }

    private void migrateAfterUnlock(boolean wasUnlocked) {
        try {
            migrationRunner.migrateIfUnlocked();
        } catch (RuntimeException ex) {
            if (!wasUnlocked) {
                crypto.lock();
            }
            throw new BadCredentialsException("无法迁移加密数据，请联系系统管理员");
        }
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
