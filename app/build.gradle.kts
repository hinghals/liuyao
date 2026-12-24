import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 发布签名：密码不写进仓库，从 keystore/keystore.properties 读（该文件不进版本库）。
// 文件缺失时（例如 CI 上只跑单测）自动退回"不签名"，`assembleDebug` 不受影响。
val keystorePropsFile = rootProject.file("keystore/keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { load(it) }
    }
}

android {
    namespace = "com.liuyao.demo"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.liuyao.demo"
        minSdk = 26
        targetSdk = 37
        versionCode = 11
        versionName = "0.3.1"
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // v0.2.0 起开启 R8：真机冒烟覆盖启动、投爻、重启后再发布。
            // 规则见 proguard-rules.pro；物理/存储格式不受裁剪影响。
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = if (keystorePropsFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            // 调试包与发布包同 applicationId、不同签名：debug 盖不上 release，
            // 只能先卸载。测试前请确认发布版的历史数据是否还要——卸载会清空。
            // 若要并存，改成 applicationIdSuffix = ".debug"（届时 run-as 的包名也要跟着变）。
            applicationIdSuffix = ""
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        lintConfig = file("lint.xml")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation(libs.junit4)

    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    // ViewModel 持有采集/投掷状态；runtime-compose 提供 collectAsStateWithLifecycle
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.runtime.compose)
}
