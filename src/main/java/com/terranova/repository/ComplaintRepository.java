package com.terranova.repository;

import com.terranova.model.Complaint;
import com.terranova.model.ComplaintStatus;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface ComplaintRepository extends MongoRepository<Complaint, String> {

    List<Complaint> findByUserIdOrderByCreatedAtDesc(String userId);

    List<Complaint> findAllByOrderByCreatedAtDesc();

    List<Complaint> findByStatusOrderByCreatedAtDesc(ComplaintStatus status);

    long countByStatusIn(Collection<ComplaintStatus> statuses);
}
