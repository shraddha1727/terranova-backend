package com.terranova.repository;

import com.terranova.model.Station;
import com.terranova.model.StationStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface StationRepository extends MongoRepository<Station, String> {

    long countByStatus(StationStatus status);
}
