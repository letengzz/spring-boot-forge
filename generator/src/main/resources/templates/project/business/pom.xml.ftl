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

    <artifactId>business</artifactId>
    <packaging>pom</packaging>
    <name>business</name>
    <description>业务中心：按领域拆分的业务模块</description>

    <modules>
        <module>user-center</module>
        <module>product-center</module>
    </modules>
</project>
