// Plugin versions (the classpath of this script) -> buildscript-gradle.lockfile.
buildscript {
    configurations.classpath { resolutionStrategy.activateDependencyLocking() }
}

plugins {
    application
    id("com.diffplug.spotless") version "8.12.0"
}

group = "dev.teashop"

java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

repositories { mavenCentral() }

// Like uv.lock: every resolved version, transitive ones included, is pinned in
// gradle.lockfile; STRICT fails if a configuration has no lock state. Artifact
// sha256 sums are checked against gradle/verification-metadata.xml.
// After changing a dependency: scripts/gradle-lock.sh
dependencyLocking {
    lockAllConfigurations()
    lockMode = LockMode.STRICT
}

dependencies {
    // Same release line as fory-compiler, which protoc-gen-fory pins exactly.
    implementation("org.apache.fory:fory-core:1.7.8")
    implementation("org.apache.pulsar:pulsar-client:4.0.14")
    runtimeOnly("org.slf4j:slf4j-simple:2.0.20")

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.20")
}

// Fory code from proto/ via buf + the pinned protoc-gen-fory (uv.lock).
// Writes Java, Python, Dart and TypeScript; only Java is compiled here.
val foryOut = layout.buildDirectory.dir("generated/sources/fory")
val generateFory by tasks.registering(Exec::class) {
    description = "Generates Fory code from proto/ (uv run buf generate)."
    inputs.dir("proto")
    inputs.files("uv.lock", "pyproject.toml")
    outputs.dir(foryOut)
    commandLine("uv", "run", "--locked", "buf", "generate", "--template", "proto/buf.gen.yaml")
    val out = foryOut
    doFirst { out.get().asFile.deleteRecursively() }
}
sourceSets.main {
    java.srcDir(files(foryOut.map { it.dir("java") }).builtBy(generateFory))
}

application { mainClass = "dev.teashop.orders.producer.ProducerApp" }

tasks.test {
    useJUnitPlatform { excludeTags("integration", "xlang") }
}

// Needs a running Pulsar (teashop-infra), see PULSAR_SERVICE_URL.
val integrationTest by tasks.registering(Test::class) {
    description = "Runs tests tagged 'integration' against a running Pulsar."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    shouldRunAfter(tasks.test)
}

// Decodes what other languages wrote back (scripts/xlang.sh <lang> first).
val xlangTest by tasks.registering(Test::class) {
    description = "Decodes build/xlang/<lang>/ in Java and compares with the fixtures."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("xlang") }
    systemProperty("xlang.dir", layout.buildDirectory.dir("xlang").get().asFile.path)
    outputs.upToDateWhen { false }
}

// Golden binaries for cross-language and compatibility tests: fixtures/v1/*.bin
val writeFixtures by tasks.registering(JavaExec::class) {
    description = "Writes golden Fory binaries for every message to fixtures/."
    group = "verification"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "dev.teashop.orders.fixtures.WriteFixtures"
    args(layout.projectDirectory.dir("fixtures").asFile.path)
}

spotless {
    java {
        target("src/**/*.java")
        googleJavaFormat()
    }
}

// Resolves every resolvable configuration, so --write-locks and
// --write-verification-metadata cover them all (scripts/gradle-lock.sh).
tasks.register("resolveAndLockAll") {
    description = "Resolves all configurations."
    notCompatibleWithConfigurationCache("resolves configurations at execution time")
    doLast { configurations.filter { it.isCanBeResolved }.forEach { it.resolve() } }
}
