package com.terranova.repository;

import com.terranova.model.ChargingPoint;
import com.terranova.model.PointStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ChargingPointRepository extends MongoRepository<ChargingPoint, String> {

    List<ChargingPoint> findByStationIdOrderByPointNumberAsc(String stationId);

    boolean existsByStationIdAndPointNumber(String stationId, String pointNumber);

    long countByStatus(PointStatus status);

    void deleteByStationId(String stationId);
}
