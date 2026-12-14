package com.bpmengine.repository;

import com.bpmengine.entity.OutboxEvent;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
}
