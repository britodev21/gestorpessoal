package tech.brunobrito.gestorpessoal;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;

/**
 * Regras de dependência do monólito modular (docs/architecture.md §5.1):
 * um módulo usa outro apenas pelos serviços de {@code application/}; {@code shared} não depende de módulos.
 */
@AnalyzeClasses(packages = ModuleBoundariesTest.BASE, importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundariesTest {

    static final String BASE = "tech.brunobrito.gestorpessoal";
    private static final List<String> MODULES = List.of("auth", "user", "tenant", "category");
    private static final List<String> INTERNAL_LAYERS = List.of("api", "config", "domain", "infrastructure");

    @ArchTest
    static final ArchRule sharedDependsOnNoModule = noClasses()
            .that().resideInAPackage(BASE + ".shared..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    MODULES.stream().map(module -> BASE + "." + module + "..").toArray(String[]::new));

    @ArchTest
    static void modulesUseOtherModulesOnlyThroughApplication(JavaClasses classes) {
        for (String module : MODULES) {
            String[] internals = INTERNAL_LAYERS.stream()
                    .map(layer -> BASE + "." + module + "." + layer + "..")
                    .toArray(String[]::new);
            noClasses()
                    .that().resideOutsideOfPackage(BASE + "." + module + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(internals)
                    .as("Somente o módulo '" + module + "' acessa suas camadas internas")
                    .check(classes);
        }
    }
}
