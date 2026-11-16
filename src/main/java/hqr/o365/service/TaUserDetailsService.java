package hqr.o365.service;

import org.springframework.beans.factory.annotation.Autowired;
import java.util.ArrayList;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

import hqr.o365.dao.TaUserRepo;
import hqr.o365.domain.TaUser;

@Component
public class TaUserDetailsService implements UserDetailsService{

	@Autowired
	private TaUserRepo tup;
	
	@Override
	public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
		TaUser taUser = tup.findByUserId(username);
		if(taUser!=null) {
			String role = taUser.getRole() == null || taUser.getRole().trim().isEmpty()
					? "ADMIN" : taUser.getRole().trim().toUpperCase();
			List<GrantedAuthority> authorities = new ArrayList<GrantedAuthority>();
			authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
			if ("ADMIN".equals(role)) {
				authorities.add(new SimpleGrantedAuthority("ROLE_OPERATOR"));
				authorities.add(new SimpleGrantedAuthority("ROLE_VIEWER"));
			} else if ("OPERATOR".equals(role)) {
				authorities.add(new SimpleGrantedAuthority("ROLE_VIEWER"));
			}
			return new User(username, taUser.getPasswd(), taUser.getEnabled() == null || taUser.getEnabled(), true, true, true, authorities);
		}
		else {
			return null;
		}
	}

}
