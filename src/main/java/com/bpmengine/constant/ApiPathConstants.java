package com.bpmengine.constant;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ApiPathConstants {

  public static final String BASE_PATH = "/api/v1";
  public static final String APPLICATIONS = BASE_PATH + "/applications";
  public static final String BY_ID = "/{id}";
}
