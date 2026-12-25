package dev.fnc314.gradle.plugins.buildviewer

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.ext.list.withPackage
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import kotlin.test.Test

/**
 * Konsist architectural and coding standards tests for `gradle-build-viewer`.
 */
internal class KonsistStandardsTest {
  private val productionScope = Konsist.scopeFromProduction()

  @Test
  fun allProductionClassesHaveExplicitVisibility() {
    productionScope.classes().assertTrue {
      it.hasPublicModifier || it.hasInternalModifier || it.hasPrivateModifier || it.hasProtectedModifier
    }
  }

  @Test
  fun allNonPrivateProductionClassesHaveKDoc() {
    productionScope
      .classes()
      .filterNot { it.hasPrivateModifier }
      .assertTrue { it.hasKDoc }
  }

  @Test
  fun allNonPrivateProductionFunctionsHaveKDoc() {
    productionScope
      .functions()
      .filterNot { it.hasPrivateModifier || it.hasOverrideModifier }
      .assertTrue { it.hasKDoc }
  }

  @Test
  fun modelPackageDoesNotDependOnPluginPackages() {
    productionScope
      .files
      .withPackage("..model..")
      .assertFalse { file ->
        file.imports.any { imp ->
          imp.name.contains(".buildviewer.project.") || imp.name.contains(".buildviewer.settings.")
        }
      }
  }
}
