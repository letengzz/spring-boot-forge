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

    <artifactId>platform</artifactId>
    <packaging>pom</packaging>
    <name>platform</name>
    <description>平台基础：契约、通用能力、横切核心</description>

    <modules>
        <module>platform-api</module>
        <module>platform-common</module>
        <module>platform-core</module>
        [#list platformModules as module]
        <module>[=module]</module>
        [/#list]
    </modules>
</project>
