package io.github.fcamargosribeiro.observability;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.dependencies.SliceAssignment;
import com.tngtech.archunit.library.dependencies.SliceIdentifier;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * CA-21 da SPEC-001, CA-15 da SPEC-002 e CA-21 da SPEC-003: fronteiras entre componentes (CODING_STANDARDS §2), verificadas sobre o
 * core e o starter juntos.
 * Um componente é o pacote logo abaixo do pacote base; em {@code integration}, o subpacote seguinte.
 */
@AnalyzeClasses(packages = ComponentBoundariesTest.BASE, importOptions = ImportOption.DoNotIncludeTests.class)
class ComponentBoundariesTest {

    static final String BASE = "io.github.fcamargosribeiro.observability";

    @ArchTest
    static final ArchRule noCyclesBetweenComponents =
            slices().assignedFrom(byComponent()).should().beFreeOfCycles();

    @ArchTest
    static final ArchRule componentsOnlyUseTheApiOfOtherComponents =
            classes().that().resideInAPackage(BASE + "..")
                    .should(onlyUseApiPackagesOfOtherComponents());

    private static ArchCondition<JavaClass> onlyUseApiPackagesOfOtherComponents() {
        return new ArchCondition<>("only use the api package of other components") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                    String targetPackage = dependency.getTargetClass().getPackageName();
                    boolean crossesIntoAnotherComponent = targetPackage.startsWith(BASE + ".")
                            && !component(targetPackage).equals(component(origin.getPackageName()));
                    if (crossesIntoAnotherComponent
                            && !targetPackage.equals(BASE + "." + component(targetPackage) + ".api")) {
                        events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                    }
                }
            }
        };
    }

    private static SliceAssignment byComponent() {
        return new SliceAssignment() {
            @Override
            public SliceIdentifier getIdentifierOf(JavaClass javaClass) {
                String packageName = javaClass.getPackageName();
                boolean insideBase = packageName.equals(BASE) || packageName.startsWith(BASE + ".");
                return insideBase ? SliceIdentifier.of(component(packageName)) : SliceIdentifier.ignore();
            }

            @Override
            public String getDescription() {
                return "components of " + BASE;
            }
        };
    }

    /** Uma classe direto no pacote base não pertence a nenhum componente e é tratada como um componente à parte. */
    private static String component(String packageName) {
        if (packageName.equals(BASE)) {
            return "(base)";
        }
        String[] segments = packageName.substring(BASE.length() + 1).split("\\.");
        if (segments[0].equals("integration") && segments.length > 1) {
            return segments[0] + "." + segments[1];
        }
        return segments[0];
    }
}
