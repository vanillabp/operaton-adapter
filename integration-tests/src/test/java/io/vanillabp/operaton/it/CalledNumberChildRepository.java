package io.vanillabp.operaton.it;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CalledNumberChildRepository extends JpaRepository<CalledNumberChildAggregate, Long> {

}
