logging:
  level:
    root: WARN
    [=basePackage]: INFO

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics
  endpoint:
    health:
      probes:
        enabled: true

server:
  port: [=environments.prod.ports['admin-web']]
spring:
  application:
    name: admin-web
[#if environments.prod.datasource??]
  datasource:
    url: "[=environments.prod.datasource.url?json_string]"
    username: "[=environments.prod.datasource.username?json_string]"
    password: "[=environments.prod.datasource.password?json_string]"
    driver-class-name: "[=environments.prod.datasource.driver?json_string]"
[/#if]
