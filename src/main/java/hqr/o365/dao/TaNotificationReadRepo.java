package hqr.o365.dao;

import java.util.Date;

import org.springframework.data.jpa.repository.JpaRepository;

import hqr.o365.domain.TaNotificationRead;

public interface TaNotificationReadRepo extends JpaRepository<TaNotificationRead, String> {
    long deleteByReadAtBefore(Date cutoff);
}
