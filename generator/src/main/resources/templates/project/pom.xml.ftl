<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>[=springBootVersion]</version>
        <relativePath/>
    </parent>

    <groupId>[=groupId]</groupId>
    <artifactId>[=projectName]-parent</artifactId>
    <version>[=version]</version>
    <packaging>pom</packaging>
    <name>[=projectName]-parent</name>
    <description>Layered Spring Boot 4 project: platform / business / integration / application</description>

    <modules>
        <module>platform</module>
        <module>business</module>
        <module>integration</module>
        <module>application</module>
    </modules>

    <properties>
        <java.version>[=javaVersion]</java.version>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <!-- 覆盖 Boot BOM 管理的 Jackson，确保包含最新安全修复 -->
        <jackson-bom.version>3.1.10</jackson-bom.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>platform-api</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>platform-common</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>platform-core</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>user-center</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>product-center</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>third-party-api</artifactId>
                <version>${project.version}</version>
            </dependency>
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>message-queue</artifactId>
                <version>${project.version}</version>
            </dependency>
            [#list managedDependencies as dep]
            <dependency>
                <groupId>${project.groupId}</groupId>
                <artifactId>[=dep.artifactId]</artifactId>
                <version>${project.version}</version>
            </dependency>
            [/#list]
        </dependencies>
    </dependencyManagement>

    <build>
        <pluginManagement>
            <plugins>
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-compiler-plugin</artifactId>
                    <configuration>
                        <compilerArgs>
                            <arg>-parameters</arg>
                        </compilerArgs>
                    </configuration>
                </plugin>
            </plugins>
        </pluginManagement>
    </build>
</project>
