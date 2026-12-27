package dev.fnc314.gradle.plugins.buildviewer

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import com.lemonappdev.konsist.api.declaration.KoInterfaceDeclaration
import com.lemonappdev.konsist.api.declaration.KoPropertyDeclaration
import com.lemonappdev.konsist.api.ext.list.withPackage
import com.lemonappdev.konsist.api.provider.KoContainingDeclarationProvider
import com.lemonappdev.konsist.api.provider.KoKDocProvider
import com.lemonappdev.konsist.api.provider.modifier.KoOverrideModifierProvider
import com.lemonappdev.konsist.api.provider.modifier.KoVisibilityModifierProvider
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import kotlin.test.Test

/**
 * Konsist architectural and coding standards tests for `gradle-build-viewer`,
 * mirroring the conventions enforced in `fnc314/ai-job-tracker`.
 */
internal class KonsistStandardsTest {
  private val productionScope: KoScope = Konsist.scopeFromProduction()
  private val testScope: KoScope = Konsist.scopeFromTest()

  /** Verifies all production declarations declare explicit visibility modifiers. */
  @Test
  internal fun allProductionDeclarationsHaveExplicitVisibility() {
    productionScope.assertExplicitVisibility()
  }

  /** Verifies all test declarations declare explicit visibility modifiers. */
  @Test
  internal fun allTestDeclarationsHaveExplicitVisibility() {
    testScope.assertExplicitVisibility()
  }

  /** Verifies all non-private production declarations have KDoc documentation. */
  @Test
  internal fun allNonPrivateProductionDeclarationsHaveKDoc() {
    productionScope.assertNonPrivateHaveKDoc()
  }

  /** Verifies all non-private test declarations have KDoc documentation. */
  @Test
  internal fun allNonPrivateTestDeclarationsHaveKDoc() {
    testScope.assertNonPrivateHaveKDoc()
  }

  /** Verifies public production functions declare explicit return types where required (compatible with Detekt `NoUnitReturn`). */
  @Test
  internal fun allPublicProductionFunctionsDeclareReturnTypes() {
    productionScope
      .functions(includeNested = true, includeLocal = false)
      .filter { it.hasPublicModifier && !it.hasOverrideModifier }
      .assertTrue { it.hasReturnType() || !it.hasExpressionBody }
  }

  /** Verifies production and test sources avoid `@Suppress` and `@file:Suppress` annotations. */
  @Test
  internal fun noSuppressAnnotationsExist() {
    val allScopes = listOf(productionScope, testScope)
    for (scope in allScopes) {
      scope.files.assertFalse { file ->
        file.annotations.any { it.name == "Suppress" }
      }
      val declarations =
        scope.classes(includeNested = true) +
          scope.interfaces(includeNested = true) +
          scope.objects(includeNested = true) +
          scope.functions(includeNested = true, includeLocal = false) +
          scope.properties(includeNested = true)
      declarations.assertFalse { decl ->
        decl.annotations.any { it.name == "Suppress" }
      }
    }
  }

  /** Verifies all package declarations start with the canonical root and match physical directories. */
  @Test
  internal fun packagesStartWithCanonicalRootAndMatchDirectories() {
    val allFiles = productionScope.files + testScope.files
    allFiles.assertTrue { file ->
      val pkg = file.packagee?.name ?: return@assertTrue false
      val expectedSubpath = pkg.replace('.', '/')
      pkg.startsWith(CANONICAL_PACKAGE_ROOT) &&
        file.path.replace('\\', '/').substringBeforeLast('/').endsWith(expectedSubpath)
    }
  }

  /** Verifies non-sealed single-abstract-method interfaces use `fun interface` with `operator fun invoke`. */
  @Test
  internal fun singleAbstractMethodInterfacesUseFunAndInvoke() {
    val samInterfaces =
      productionScope
        .interfaces(includeNested = true)
        .filterNot { it.hasSealedModifier }
        .filter { iface ->
          val abstractFns = iface.functions(includeNested = false).filterNot { it.hasBlockBody || it.hasExpressionBody }
          val abstractProps = iface.properties(includeNested = false).filterNot { it.hasGetter }
          abstractFns.size == 1 && abstractProps.isEmpty()
        }
    samInterfaces.assertTrue { iface ->
      val singleFn = iface.functions(includeNested = false).first { !it.hasBlockBody && !it.hasExpressionBody }
      iface.hasFunModifier && singleFn.name == "invoke" && singleFn.hasOperatorModifier
    }
  }

  /** Verifies `model` remains pure without plugin, client, UI, CLI, Gradle, or Clikt dependencies. */
  @Test
  internal fun modelPackageRemainsPure() {
    productionScope.files.withPackage("..model..").assertFalse { file ->
      file.imports.any { imp ->
        val name = imp.name
        name.contains(".buildviewer.project.") ||
          name.contains(".buildviewer.settings.") ||
          name.contains(".buildviewer.client.") ||
          name.contains(".buildviewer.ui.") ||
          name.contains(".buildviewer.cli.") ||
          name.startsWith("org.gradle.") ||
          name.startsWith("com.github.ajalt.")
      }
    }
  }

  /** Verifies `client`, `ui`, and `cli` packages remain decoupled from Gradle and plugin packages. */
  @Test
  internal fun viewerLayerPackagesRespectBoundaries() {
    productionScope.files.withPackage("..client..").assertFalse { file ->
      file.imports.any { imp ->
        val name = imp.name
        name.contains(".buildviewer.project.") ||
          name.contains(".buildviewer.settings.") ||
          name.contains(".buildviewer.ui.") ||
          name.contains(".buildviewer.cli.") ||
          name.startsWith("org.gradle.")
      }
    }
    productionScope.files.withPackage("..ui..").assertFalse { file ->
      file.imports.any { imp ->
        val name = imp.name
        name.contains(".buildviewer.project.") ||
          name.contains(".buildviewer.settings.") ||
          name.contains(".buildviewer.cli.") ||
          name.startsWith("org.gradle.")
      }
    }
    productionScope.files.withPackage("..cli..").assertFalse { file ->
      file.imports.any { imp ->
        val name = imp.name
        name.contains(".buildviewer.project.") ||
          name.contains(".buildviewer.settings.") ||
          name.startsWith("org.gradle.")
      }
    }
  }

  /** Verifies `settings` and `project` plugin packages remain isolated from CLI and unrelated viewer layers. */
  @Test
  internal fun pluginPackagesRespectBoundaries() {
    productionScope.files.withPackage("..settings..").assertFalse { file ->
      file.imports.any { imp ->
        val name = imp.name
        name.contains(".buildviewer.client.") ||
          name.contains(".buildviewer.ui.") ||
          name.contains(".buildviewer.cli.")
      }
    }
    productionScope.files.withPackage("..project..").assertFalse { file ->
      file.imports.any { imp -> imp.name.contains(".buildviewer.cli.") }
    }
  }

  private fun KoScope.assertExplicitVisibility() {
    val declarations =
      classes(includeNested = true) +
        interfaces(includeNested = true) +
        objects(includeNested = true) +
        functions(includeNested = true, includeLocal = false) +
        properties(includeNested = true)

    declarations.assertTrue { decl ->
      decl.hasPublicModifier ||
        decl.hasInternalModifier ||
        decl.hasPrivateModifier ||
        decl.hasProtectedModifier ||
        (decl as? KoOverrideModifierProvider)?.hasOverrideModifier == true ||
        (decl as? KoContainingDeclarationProvider)?.containingDeclaration is KoInterfaceDeclaration
    }
  }

  private fun KoScope.assertNonPrivateHaveKDoc() {
    val declarations =
      classes(includeNested = true) +
        interfaces(includeNested = true) +
        objects(includeNested = true) +
        functions(includeNested = true, includeLocal = false) +
        properties(includeNested = true)

    declarations
      .filter { it.isMoreVisibleThanPrivate() }
      .filterNot { (it as? KoOverrideModifierProvider)?.hasOverrideModifier == true }
      .assertTrue { decl ->
        decl.hasKDoc || (decl is KoPropertyDeclaration && decl.isDocumentedOnContainingClass())
      }
  }

  private fun KoVisibilityModifierProvider.isMoreVisibleThanPrivate(): Boolean {
    if (hasPrivateModifier) {
      return false
    }
    return hasPublicModifier ||
      hasInternalModifier ||
      hasProtectedModifier ||
      (this as? KoContainingDeclarationProvider)?.containingDeclaration is KoInterfaceDeclaration
  }

  private fun KoPropertyDeclaration.isDocumentedOnContainingClass(): Boolean {
    if (!isConstructorDefined) return false
    val owner = containingDeclaration as? KoClassDeclaration ?: return false
    val ownerKDoc = (owner as KoKDocProvider).kDoc?.text ?: return false
    return ownerKDoc.contains("@property $name")
  }

  private companion object {
    private const val CANONICAL_PACKAGE_ROOT: String = "dev.fnc314.gradle.plugins.buildviewer"
  }
}
