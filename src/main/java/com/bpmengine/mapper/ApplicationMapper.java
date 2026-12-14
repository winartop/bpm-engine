package com.bpmengine.mapper;

import com.bpmengine.dto.application.response.ApplicationCreatedResponse;
import com.bpmengine.dto.application.response.ApplicationResponse;
import com.bpmengine.dto.application.response.AuditLogResponse;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.ApplicationAuditLog;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ApplicationMapper {
  @Mapping(target = "applicationId", source = "application.id")
  @Mapping(target = "isSlaBreached", source = "application.slaBreached")
  @Mapping(target = "nationalId", source = "application.nationalId", qualifiedByName = "maskNationalId")
  @Mapping(target = "auditLogs", source = "auditLogs")
  ApplicationResponse toResponse(Application application, String currentActivityId, List<AuditLogResponse> auditLogs);

  @Mapping(target = "applicationId", source = "id")
  ApplicationCreatedResponse toCreatedResponse(Application application);

  AuditLogResponse toAuditLogResponse(ApplicationAuditLog log);

  /** 16 digits, validated on submit. */
  @Named("maskNationalId")
  static String maskNationalId(String nationalId) {
    return nationalId.substring(0, 4) + "********" + nationalId.substring(12);
  }
}
