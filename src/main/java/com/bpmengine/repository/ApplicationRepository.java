package com.bpmengine.repository;

import com.bpmengine.entity.Application;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ApplicationRepository extends JpaRepository<Application, UUID>, JpaSpecificationExecutor<Application> {
  @Query(value = "select nextval('application_number_seq')", nativeQuery = true)
  long nextApplicationNumber();
}
