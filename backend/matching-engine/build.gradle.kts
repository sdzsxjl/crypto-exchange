dependencies {
    implementation(project(":common"))

    // Spring Boot
    implementation("org.springframework.boot:spring-boot-starter")

    // gRPC Server
    implementation("net.devh:grpc-server-spring-boot-starter:3.1.0.RELEASE")

    // LMAX Disruptor
    implementation("com.lmax:disruptor:4.0.0")

    // Chronicle Queue (WAL)
    implementation("net.openhft:chronicle-queue:5.25ea7")

    // Kafka
    implementation("org.springframework.kafka:spring-kafka")

    // Testing - JMH benchmarking
    testImplementation("org.openjdk.jmh:jmh-core:1.37")
    testAnnotationProcessor("org.openjdk.jmh:jmh-generator-annprocess:1.37")
}
