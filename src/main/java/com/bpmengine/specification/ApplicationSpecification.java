package com.bpmengine.specification;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.entity.Application;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.domain.Specification;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ApplicationSpecification {

  /** A null filter matches everything. */
  public static Specification<Application> matches(ApplicationStatus status, Boolean slaBreached) {
    return (root, query, builder) -> {
      List<Predicate> predicates = new ArrayList<>();
      if (status != null) {
        predicates.add(builder.equal(root.get("status"), status));
      }
      if (slaBreached != null) {
        predicates.add(builder.equal(root.get("slaBreached"), slaBreached));
      }
      return builder.and(predicates.toArray(Predicate[]::new));
    };
  }
}
