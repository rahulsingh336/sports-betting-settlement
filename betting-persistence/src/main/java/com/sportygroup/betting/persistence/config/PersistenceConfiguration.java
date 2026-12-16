package com.sportygroup.betting.persistence.config;

import com.sportygroup.betting.persistence.entity.Bet;
import com.sportygroup.betting.persistence.repository.BetRepository;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EntityScan(basePackageClasses = Bet.class)
@EnableJpaRepositories(
        basePackageClasses = BetRepository.class
)
public class PersistenceConfiguration {
}