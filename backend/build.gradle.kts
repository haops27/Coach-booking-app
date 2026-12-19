plugins {
    kotlin("jvm") version "2.2.20"
    kotlin("plugin.serialization") version "2.2.20"
    application
}
repositories { mavenCentral() }
kotlin { jvmToolchain(17) }
application { mainClass.set("com.veque.backend.ApplicationKt") }
dependencies {
    listOf("core", "netty", "content-negotiation", "status-pages", "call-logging", "auth-jwt", "cors", "rate-limit").forEach {
        implementation("io.ktor:ktor-server-$it:3.3.3")
    }
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.3.3")
    implementation("com.zaxxer:HikariCP:6.3.0")
    implementation("org.flywaydb:flyway-core:11.8.2")
    implementation("org.flywaydb:flyway-database-postgresql:11.8.2")
    implementation("org.postgresql:postgresql:42.7.7")
    implementation("at.favre.lib:bcrypt:0.10.2")
    implementation("ch.qos.logback:logback-classic:1.5.18")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testImplementation("io.ktor:ktor-server-test-host:3.3.3")
}
tasks.test {
    useJUnitPlatform()
    // Database state is external; integration tests must not reuse an up-to-date result.
    outputs.upToDateWhen { System.getenv("TEST_DB_URL").isNullOrBlank() }
    inputs.property("databaseTestsEnabled", !System.getenv("TEST_DB_URL").isNullOrBlank())
    testLogging { events("passed", "skipped", "failed") }
}
tasks.register<JavaExec>("seedDemo") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.veque.backend.SeedDemoKt")
}
