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

    <artifactId>mobile-api</artifactId>
    <name>mobile-api</name>
    <description>交付形态：移动端精简 API，只暴露摘要表示</description>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <mainClass>[=basePackage].application.mobile.MobileApiApplication</mainClass>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
