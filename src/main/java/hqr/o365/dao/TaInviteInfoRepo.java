package hqr.o365.dao;

import java.util.Date;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import hqr.o365.domain.TaInviteInfo;

@Repository
public interface TaInviteInfoRepo extends JpaRepository<TaInviteInfo, String> {
    List<TaInviteInfo> findBySeqNoOrderByStartDtDesc(int seqNo);

    @Transactional
    @Modifying
    @Query("update TaInviteInfo t set t.inviteStatus = '2' "
            + "where t.inviteId = :inviteId and t.inviteStatus = '1' "
            + "and (t.startDt is null or t.startDt <= :now) "
            + "and (t.endDt is null or t.endDt >= :now)")
    int claimInvite(@Param("inviteId") String inviteId, @Param("now") Date now);
}
