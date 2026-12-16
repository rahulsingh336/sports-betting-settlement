package com.sportygroup.betting.persistence.repository;

import com.sportygroup.betting.persistence.entity.BetStatus;
import com.sportygroup.betting.persistence.entity.Bet;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BetRepository extends JpaRepository<Bet, Long> {
    List<Bet> findByEventIdAndStatus(Long eventId, BetStatus status);
}
