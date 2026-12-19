<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>[=groupId]</groupId>
        <artifactId>application</artifactId>
        <version>[=version]</version>
    </parent>

    <artifactId>admin-web</artifactId>
    <name>admin-web</name>
    <description>交付形态：管理后台 Web API，含完整字段与 API 版本控制</description>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <mainClass>[=basePackage].application.admin.AdminWebApplication</mainClass>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
