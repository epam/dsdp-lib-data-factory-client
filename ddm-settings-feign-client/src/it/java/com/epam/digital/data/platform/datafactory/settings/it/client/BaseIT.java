/*
 * Copyright 2021 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.datafactory.settings.it.client;

import com.epam.digital.data.platform.datafactory.settings.it.builder.StubRequest;
import com.epam.digital.data.platform.datafactory.settings.it.config.WireMockConfig;
import com.epam.digital.data.platform.datafactory.settings.client.UserSettingsFeignClient;
import com.epam.digital.data.platform.datafactory.settings.config.UserSettingsFeignDecoderConfiguration;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.matching.UrlPattern;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;

import java.util.Objects;
import java.util.function.Function;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.DELETE;

@ActiveProfiles("test")
@SpringBootTest(classes = {UserSettingsFeignDecoderConfiguration.class,
    WireMockConfig.class})
@EnableAutoConfiguration
@EnableFeignClients(clients = UserSettingsFeignClient.class)
public abstract class BaseIT {

  @Autowired
  @Qualifier("userSettingsFeignClientWireMock")
  public WireMockServer userSettingsFeignClientWireMock;

  protected List<ServeEvent> getServedRequests() {
    return userSettingsFeignClientWireMock.getAllServeEvents();
  }

  protected void mockUserSettingsFeignClient(StubRequest stubRequest) {
    mockRequest(userSettingsFeignClientWireMock, stubRequest);
  }

  private void mockRequest(WireMockServer mockServer, StubRequest stubRequest) {
    var mappingBuilderMethod = getMappingBuilderMethod(stubRequest.getMethod());
    var mappingBuilder = mappingBuilderMethod.apply(urlPathEqualTo(stubRequest.getPath()));
    stubRequest.getQueryParams()
        .forEach((param, value) -> mappingBuilder.withQueryParam(param, equalTo(value)));
    stubRequest.getRequestHeaders().forEach(
        (header, value) -> mappingBuilder.withHeader(header, equalTo(value)));
    if (Objects.nonNull(stubRequest.getRequestBody())) {
      mappingBuilder.withRequestBody(stubRequest.getRequestBody());
    }

    var response = aResponse().withStatus(stubRequest.getStatus());
    stubRequest.getResponseHeaders()
        .forEach((header, values) -> response.withHeader(header, values.toArray(new String[0])));
    if (Objects.nonNull(stubRequest.getResponseBody())) {
      response.withBody(stubRequest.getResponseBody());
    }

    mockServer.stubFor(mappingBuilder.willReturn(response));
  }

  private Function<UrlPattern, MappingBuilder> getMappingBuilderMethod(HttpMethod method) {
    if (method.equals(GET)) {
      return WireMock::get;
    }
    if (method.equals(PUT)) {
      return WireMock::put;
    }
    if (method.equals(POST)) {
      return WireMock::post;
    }
    if (method.equals(DELETE)) {
      return WireMock::delete;
    }
    throw new IllegalStateException("Stub method isn't defined");
  }
}
