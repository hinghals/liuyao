import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// 用 JDK 27 编译（本机 JAVA_HOME），但字节码必须是 Android 吃得下的。
// d8（build-tools 37）实测接受上限是 major 69 / Java 25，major 71（Java 27）直接拒：
//   IllegalArgumentException: Unsupported class file major version 71
// core 在 v0.2 要被 app 模块复用，所以这里钉在 17（major 61），
// 并用 -Xjdk-release 挡住"编译期看得见 Java 27 API、运行期没有"的坑。
kotlin {
    jvmToolchain(27)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xjdk-release=17")
        // 质量闸门：警告即错误。现在全仓零警告，别让它悄悄退化。
        allWarningsAsErrors.set(true)
    }
}

// 让 compileJava 与 compileKotlin 的目标一致，否则 Gradle 9 直接判不一致而失败
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.test {
    useJUnitPlatform {
        // 慢测试与基准默认不跑，见 :core:slowTest / :core:benchTest
        excludeTags("slow", "bench")
    }
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// 性能基准：gradle :core:benchTest
tasks.register<Test>("benchTest") {
    group = "verification"
    description = "跑打 bench tag 的性能基准"
    useJUnitPlatform { includeTags("bench") }
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    maxHeapSize = "2g"
    // 采样剖析：产物在 core/build/bench.jfr，用 jfr print 看
    jvmArgs("-XX:StartFlightRecording=filename=build/bench.jfr,settings=profile,dumponexit=true")
    testLogging {
        events("passed", "failed")
        showStandardStreams = true
    }
}

// 规范 §3.8：纯 JVM 测试 < 5 s，慢测试进单独的 tag
tasks.register<Test>("slowTest") {
    group = "verification"
    description = "跑打 slow tag 的统计测试（T-CONVERGE / T-CORR）"
    useJUnitPlatform { includeTags("slow") }
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    // 透传 -Dstats.n=2000 给测试 JVM（Gradle 默认不继承命令行系统属性）
    systemProperty("stats.n", providers.systemProperty("stats.n").getOrElse("200"))
    maxHeapSize = "2g"
    testLogging {
        events("passed", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}
