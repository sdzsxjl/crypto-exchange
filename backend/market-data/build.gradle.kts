dependencies {
    implementation(project(":common"))

    // Spring Boot WebFlux (for WebSocket)
    implementation("org.springframework.boot:spring-boot-starter-webflux")

    // JPA
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    runtimeOnly("org.postgresql:postgresql")

    // TimescaleDB (via PostgreSQL JDBC with Timescale extensions)
    runtimeOnly("org.postgresql:postgresql")

    // gRPC
    implementation("net.devh:grpc-client-spring-boot-starter:3.1.0.RELEASE")

    // Redis
    implementation("org.springframework.boot:spring-boot-starter-data-redis")

    // Kafka
    implementation("org.springframework.kafka:spring-kafka")

    // MessagePack
    implementation("org.msgpack:msgpack-core:0.9.8")
    implementation("org.msgpack:jackson-dataformat-msgpack:0.9.8")
}
