<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>[=groupId]</groupId>
        <artifactId>[=projectName]-parent</artifactId>
        <version>[=version]</version>
    </parent>

    <artifactId>integration</artifactId>
    <packaging>pom</packaging>
    <name>integration</name>
    <description>外部集成：第三方 API 客户端、消息、缓存与持久化适配器</description>

    <modules>
        <module>third-party-api</module>
        <module>message-queue</module>
        [#list integrationModules as module]
        <module>[=module]</module>
        [/#list]
    </modules>
</project>
