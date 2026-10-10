package com.terranova.repository;

import com.terranova.model.Feedback;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface FeedbackRepository extends MongoRepository<Feedback, String> {

    List<Feedback> findByStationIdOrderByCreatedAtDesc(String stationId);

    List<Feedback> findAllByOrderByCreatedAtDesc();

    void deleteByStationId(String stationId);
}
