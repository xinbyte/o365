package hqr.o365.config;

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

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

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
    
    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String userName = authentication.getName();
        String password = (String) authentication.getCredentials();
        if (userName == null || userName.trim().isEmpty() || password == null || password.isEmpty()) {
            throw new BadCredentialsException("用户名或密码不能为空");
        }
        String remoteIP = "UnKnown";
        try {
            WebAuthenticationDetails webDtls = (WebAuthenticationDetails)authentication.getDetails();
            remoteIP = webDtls.getRemoteAddress();
        }
        catch (Exception e) {}

        UserDetails userInfo = userDetailsService.loadUserByUsername(userName);
        if (userInfo == null) {
            throw new BadCredentialsException("用户名不存在");
        }
        if (!userInfo.isEnabled()) {
            throw new DisabledException("账户已禁用");
        }
        String storedPassword = userInfo.getPassword();
        if (storedPassword == null || storedPassword.isEmpty()) {
            throw new BadCredentialsException("密码不正确");
        }
        boolean flag = storedPassword.startsWith("$2")
                ? passwordEncoder.matches(password, storedPassword)
                : passwordEncoder.matches(password, passwordEncoder.encode(storedPassword));
        if (!flag) {
            throw new BadCredentialsException("密码不正确");
        }
        else {
            if (storedPassword != null && !storedPassword.startsWith("$2")) {
                TaUser legacy = userRepo.findByUserId(userName);
                if (legacy != null) {
                    legacy.setPasswd(passwordEncoder.encode(password));
                    userRepo.save(legacy);
                    System.out.println("Migrated legacy password to BCrypt for user " + userName);
                }
            }
        	System.out.println("密码正确");
        	
        	Optional<TaMasterCd> opt1 = tmc.findById("WX_CALLBACK_IND");
        	if(opt1.isPresent()) {
        		String indicator = opt1.get().getCd();
        		if("Y".equals(indicator)) {
        			try {
        				tmc.deleteById("USER_RESPONSE");
        			}
        			catch (Exception e) {}
        			send.sendMsg(remoteIP);
        			
        			boolean isAllow = false;
        			for(int i=0;i<60;i++) {
        				try {
							Thread.sleep(1000);
						} catch (InterruptedException e) {}
        				Optional<TaMasterCd> opt2 = tmc.findById("USER_RESPONSE");
        				if(opt2.isPresent()) {
        					String reply = opt2.get().getCd();
        					if(reply!=null&&!"".equals(reply)) {
        						if("Y".equals(reply)) {
        							isAllow = true;
        						}
        						break;
        					}
        				}
        				else {
        					break;
        				}
        			}
        			//what ever the reply, delete key ty
        			try {
        				tmc.deleteById("USER_RESPONSE");
        			}
        			catch (Exception e) {}
        			
        			if(!isAllow) {
        				throw new BadCredentialsException("登录未获得批准");
        			}
        		}
        	}
        }
        
        Collection<? extends GrantedAuthority> authorities = userInfo.getAuthorities();
        return new UsernamePasswordAuthenticationToken(userInfo, password, authorities);
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return true;
    }
}
