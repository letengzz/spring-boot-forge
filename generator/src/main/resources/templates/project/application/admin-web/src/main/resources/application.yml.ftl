server:
  port: [=environments.dev.ports['admin-web']]

spring:
  application:
    name: admin-web
  threads:
    virtual:
      enabled: true
  mvc:
    apiversion:
      use:
        header: API-Version
      default: 1
  jackson:
    default-property-inclusion: non_null
[#if hasPersistence]
  datasource:
    url: "[=datasource.url?json_string]"
    driver-class-name: "[=datasource.driver?json_string]"
    username: "[=datasource.username?json_string]"
    password: "[=datasource.password?json_string]"
[/#if]
[#if jpa]
  jpa:
    hibernate:
      ddl-auto: update
[/#if]
[#if redis]
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      timeout: 3s
[/#if]
[#if saToken]
sa-token:
  token-name: forge-token
  timeout: 2592000
  active-timeout: -1
  is-concurrent: true
  is-share: false
[/#if]
[#if openapi]
springdoc:
  api-docs:
    path: /v3/api-docs
  swagger-ui:
    path: /swagger-ui.html
[/#if]

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics
  endpoint:
    health:
      probes:
        enabled: true

logging:
  level:
    [=basePackage]: INFO
[#if springSecurity]
    org.springframework.security: INFO
[/#if]
[#if structuredLogging]
  structured:
    format:
      console: ecs
[/#if]
