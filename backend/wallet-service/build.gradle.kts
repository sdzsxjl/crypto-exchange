dependencies {
    implementation(project(":common"))

    // Spring Boot Web
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")

    // JPA
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    runtimeOnly("org.postgresql:postgresql")

    // Redis
    implementation("org.springframework.boot:spring-boot-starter-data-redis")

    // Kafka
    implementation("org.springframework.kafka:spring-kafka")

    // Web3j (Ethereum/BSC)
    implementation("org.web3j:core:4.11.3")

    // BitcoinJ
    implementation("org.bitcoinj:bitcoinj-core:0.16.3")

    // HD Wallet
    implementation("com.github.komputing:khex:1.1.2")
}
