package com.terranova.repository;

import com.terranova.model.GatewayOrder;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface GatewayOrderRepository extends MongoRepository<GatewayOrder, String> {

    Optional<GatewayOrder> findByOrderId(String orderId);
}
