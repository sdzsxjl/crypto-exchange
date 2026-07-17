dependencies {
    implementation(project(":common"))

    // Spring Boot
    implementation("org.springframework.boot:spring-boot-starter")

    // Web3j (Ethereum/BSC/TRC20)
    implementation("org.web3j:core:4.11.3")

    // BitcoinJ
    implementation("org.bitcoinj:bitcoinj-core:0.16.3")

    // Kafka
    implementation("org.springframework.kafka:spring-kafka")

    // JPA (for checkpoint persistence)
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    runtimeOnly("org.postgresql:postgresql")
}
