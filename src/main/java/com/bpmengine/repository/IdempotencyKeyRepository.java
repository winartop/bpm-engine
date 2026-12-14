package com.bpmengine.repository;

import com.bpmengine.entity.IdempotencyKey;

import org.springframework.data.jpa.repository.JpaRepository;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, IdempotencyKey.Id> {
}
