import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins {
    `java-library`
    kotlin("jvm")
    jacoco
    id("org.jlleitschuh.gradle.ktlint")
    // I094: o Android lint também analisa este módulo Kotlin puro (vem com o plugin Android).
    id("com.android.lint")
}
kotlin {
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.13.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
tasks.test {
    providers.gradleProperty("testServerPort").orNull?.let { systemProperty("testServerPort", it) }
    finalizedBy(tasks.jacocoTestReport)
}
jacoco { toolVersion = "0.8.13" }
tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}
tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.80".toBigDecimal()
            }
        }
    }
}
tasks.check { dependsOn(tasks.jacocoTestCoverageVerification) }

// Mesmas regras do app: qualquer aviso do lint faz falhar a compilação.
lint {
    abortOnError = true
    warningsAsErrors = true
    // Dependem da data e da rede: uma versão nova publicada lá fora partiria a pipeline
    // sem qualquer alteração no projeto. As versões são fixas neste ficheiro.
    disable += setOf("GradleDependency", "NewerVersionAvailable")
}

ktlint { version.set("1.5.0") }
