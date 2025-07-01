plugins {
    java
    id("org.springframework.boot") version "3.3.1" apply false
    id("io.spring.dependency-management") version "1.1.5" apply false
}

allprojects {
    group = "com.exchange"
    version = "1.0.0-SNAPSHOT"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java")
    apply(plugin = "org.springframework.boot")
    apply(plugin = "io.spring.dependency-management")

    java {
        toolchain {
            languageVersion = JavaLanguageVersion.of(21)
        }
    }

    configurations {
        compileOnly {
            extendsFrom(configurations.annotationProcessor.get())
        }
    }

    dependencies {
        // Lombok
        compileOnly("org.projectlombok:lombok")
        annotationProcessor("org.projectlombok:lombok")

        // Testing
        testImplementation("org.springframework.boot:spring-boot-starter-test")
        testImplementation("org.testcontainers:testcontainers:1.19.8")
        testImplementation("org.testcontainers:junit-jupiter:1.19.8")
        testImplementation("org.testcontainers:postgresql:1.19.8")
        testImplementation("org.testcontainers:kafka:1.19.8")
    }

    tasks.withType<Test> {
        useJUnitPlatform()
    }
}

// Common module does NOT need Spring Boot plugin
project(":common") {
    bootJar { enabled = false }
    jar { enabled = true }
}
