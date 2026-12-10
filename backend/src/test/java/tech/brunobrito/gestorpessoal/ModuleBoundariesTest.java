package tech.brunobrito.gestorpessoal;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Regras de dependência do monólito modular (docs/architecture.md §5.1):
 * um módulo usa outro apenas pelos serviços de {@code application/}; {@code shared} não depende de módulos.
 * Os módulos são os pacotes de primeiro nível abaixo do pacote base, exceto {@code shared}.
 */
@AnalyzeClasses(packages = ModuleBoundariesTest.BASE, importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleBoundariesTest {

    static final String BASE = "tech.brunobrito.gestorpessoal";
    private static final String SHARED = "shared";
    private static final List<String> INTERNAL_LAYERS = List.of("api", "config", "domain", "infrastructure");

    static Set<String> modules(JavaClasses classes) {
        return classes.stream()
                .map(JavaClass::getPackageName)
                .filter(name -> name.startsWith(BASE + "."))
                .map(name -> name.substring(BASE.length() + 1).split("\\.")[0])
                .filter(module -> !module.equals(SHARED))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    @ArchTest
    static void modulesAreDiscoveredFromPackages(JavaClasses classes) {
        assertThat(modules(classes)).contains("account", "auth", "card", "category", "dashboard", "importing", "loan", "notification", "schedule", "subscription", "tenant", "transaction",
                "user");
    }

    @ArchTest
    static void sharedDependsOnNoModule(JavaClasses classes) {
        noClasses()
                .that().resideInAPackage(BASE + "." + SHARED + "..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        modules(classes).stream().map(module -> BASE + "." + module + "..").toArray(String[]::new))
                .check(classes);
    }

    @ArchTest
    static void modulesUseOtherModulesOnlyThroughApplication(JavaClasses classes) {
        for (String module : modules(classes)) {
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
