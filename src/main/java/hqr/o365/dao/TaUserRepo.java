package hqr.o365.dao;


import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import hqr.o365.domain.TaUser;

@Repository
public interface TaUserRepo extends JpaRepository<TaUser, Integer> {
	TaUser findByUserId(String userid);

	@Query("select count(u) from TaUser u where u.wrappedDek is not null and u.wrappedDek <> '' "
			+ "and (u.role is null or trim(u.role) = '' or upper(trim(u.role)) = 'ADMIN')")
	long countWrappedDek();
}
