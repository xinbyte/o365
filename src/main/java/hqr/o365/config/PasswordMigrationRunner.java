package hqr.o365.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaUser;

/**
 * Removes legacy plaintext passwords from the local platform-user table.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PasswordMigrationRunner implements CommandLineRunner {

    @Autowired
    private TaUserRepo userRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        int migrated = 0;
        for (TaUser user : userRepo.findAll()) {
            String password = user.getPasswd();
            if (password != null && !password.startsWith("$2")) {
                user.setPasswd(passwordEncoder.encode(password));
                userRepo.save(user);
                migrated++;
            }
        }
        if (migrated > 0) {
            System.out.println("Migrated " + migrated + " legacy platform password(s) to BCrypt");
        }
    }
}
