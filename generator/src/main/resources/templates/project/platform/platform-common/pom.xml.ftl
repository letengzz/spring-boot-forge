<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>[=groupId]</groupId>
        <artifactId>platform</artifactId>
        <version>[=version]</version>
    </parent>

    <artifactId>platform-common</artifactId>
    <name>platform-common</name>
    <description>平台通用能力：无业务语义的工具与约定</description>

    <dependencies>
        <dependency>
            <groupId>${project.groupId}</groupId>
            <artifactId>platform-api</artifactId>
        </dependency>
    </dependencies>
</project>
