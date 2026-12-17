fun version(name: String): String = providers.gradleProperty(name).get()

plugins {
    java
    id("org.springframework.boot")
    id("io.spring.dependency-management")
    id("org.openapi.generator")
}

group = "ru.currency.service"
version = "0.0.1-SNAPSHOT"
java.toolchain.languageVersion.set(JavaLanguageVersion.of(24))

extra["testcontainers.version"] = version("testcontainers.version")

repositories { mavenCentral() }

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("net.javacrumbs.shedlock:shedlock-spring:6.3.0")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:6.3.0")
    implementation("io.micrometer:micrometer-tracing-bridge-otel")
    implementation("io.opentelemetry:opentelemetry-exporter-otlp")
    implementation("net.logstash.logback:logstash-logback-encoder:9.0")
    implementation("com.github.loki4j:loki-logback-appender:2.0.3")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    runtimeOnly("org.postgresql:postgresql")
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val generated = layout.buildDirectory.dir("generated")
fun org.openapitools.generator.gradle.plugin.tasks.GenerateTask.springContract() {
    generatorName.set("spring")
    configOptions.set(mapOf(
        "interfaceOnly" to "true", "skipDefaultInterface" to "true",
        "useSpringBoot3" to "true", "useTags" to "true",
        "openApiNullable" to "false", "documentationProvider" to "none",
        "annotationLibrary" to "none", "hideGenerationTimestamp" to "true"
    ))
}
tasks.named<org.openapitools.generator.gradle.plugin.tasks.GenerateTask>("openApiGenerate") {
    springContract()
    inputSpec.set("$projectDir/openapi/currency-rate-service.yaml")
    outputDir.set(generated.get().asFile.absolutePath)
    apiPackage.set("ru.currency.service.generated.api")
    modelPackage.set("ru.currency.service.generated.dto")
    globalProperties.set(mapOf("apis" to "", "models" to ""))
}

val providerModels = layout.buildDirectory.dir("generated-providers")
val generateProviderModels by tasks.registering(org.openapitools.generator.gradle.plugin.tasks.GenerateTask::class) {
    springContract()
    inputSpec.set("$projectDir/openapi/provider-responses.yaml")
    outputDir.set(providerModels.get().asFile.absolutePath)
    modelPackage.set("ru.currency.service.generated.provider")
    globalProperties.set(mapOf("models" to ""))
}

sourceSets.main {
    java.srcDir(generated.map { it.dir("src/main/java") })
    java.srcDir(providerModels.map { it.dir("src/main/java") })
}
tasks.compileJava { dependsOn(tasks.openApiGenerate, generateProviderModels) }
tasks.test { useJUnitPlatform() }
