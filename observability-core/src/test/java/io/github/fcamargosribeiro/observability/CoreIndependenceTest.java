package io.github.fcamargosribeiro.observability;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * CA-21 da SPEC-001, CA-15 da SPEC-002 e CA-21 da SPEC-003: o core não depende de Spring, de SLF4J/MDC nem de APIs de transporte
 * (RNF-01, ADR-0001).
 * Esta suíte importa só as classes do core.
 */
@AnalyzeClasses(packages = "io.github.fcamargosribeiro.observability", importOptions = ImportOption.DoNotIncludeTests.class)
class CoreIndependenceTest {

    @ArchTest
    static final ArchRule coreDoesNotDependOnFrameworksLoggingOrTransport =
            noClasses().that().resideInAPackage("io.github.fcamargosribeiro.observability..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..",
                            "org.slf4j..",
                            "jakarta.servlet..",
                            "java.net.http..");
}
