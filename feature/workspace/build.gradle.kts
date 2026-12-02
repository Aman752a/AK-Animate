plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.akstudio.animate.feature.workspace"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  buildFeatures {
    compose = true
  }
}

dependencies {
  implementation(project(":core:model"))
  implementation(project(":core:common"))
  implementation(project(":core:database"))
  implementation(project(":core:storage"))
  implementation(project(":core:input"))
  implementation(project(":core:rendering"))
  implementation(project(":core:undo"))
  implementation(project(":feature:drawing"))
  implementation(project(":feature:timeline"))
  implementation(project(":feature:layers"))
  implementation(project(":feature:properties"))
  implementation(project(":feature:library"))
  implementation(project(":feature:motion"))
  implementation(project(":feature:symbols"))
  implementation(project(":feature:rigging"))
  implementation(project(":feature:audio"))
  implementation(project(":feature:camera"))
  implementation(project(":feature:scenes"))
  implementation(project(":feature:export"))
  implementation(project(":feature:settings"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.kotlinx.coroutines.android)
  testImplementation(libs.junit)
}
