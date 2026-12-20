logging:
  level:
    [=basePackage]: DEBUG

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,loggers

server:
  port: [=environments.dev.ports['mobile-api']]
spring:
  application:
    name: mobile-api-dev
[#if environments.dev.datasource??]
  datasource:
    url: "[=environments.dev.datasource.url?json_string]"
    username: "[=environments.dev.datasource.username?json_string]"
    password: "[=environments.dev.datasource.password?json_string]"
    driver-class-name: "[=environments.dev.datasource.driver?json_string]"
[/#if]
