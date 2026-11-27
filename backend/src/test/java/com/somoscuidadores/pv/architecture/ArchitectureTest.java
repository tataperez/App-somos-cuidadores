package com.somoscuidadores.pv.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reglas de la arquitectura hexagonal modular (nomenclatura del plan maestro, decisión D3):
 * {@code <módulo>.domain.(model|exception)}, {@code <módulo>.application.(port.input|port.output|usecase)},
 * {@code <módulo>.infrastructure.(rest|persistence|security|config|...)}. Ver documentation/architecture.md.
 */
@AnalyzeClasses(packages = "com.somoscuidadores.pv", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String ROOT = "com.somoscuidadores.pv.";
    private static final Pattern MODULE = Pattern.compile("^com\\.somoscuidadores\\.pv\\.([a-z]+)\\.(.*)$");

    @ArchTest
    static final ArchRule domainHasNoFrameworkDependencies = noClasses()
        .that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "org.springframework..", "jakarta..", "com.fasterxml..", "tools.jackson..", "org.hibernate..")
        .allowEmptyShould(true);

    @ArchTest
    static final ArchRule domainDoesNotDependOnOuterLayers = noClasses()
        .that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage("..application..", "..infrastructure..")
        .allowEmptyShould(true);

    @ArchTest
    static final ArchRule applicationDoesNotDependOnInfrastructure = noClasses()
        .that().resideInAPackage("..application..")
        .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
        .allowEmptyShould(true);

    @ArchTest
    static final ArchRule modulesAreFreeOfCycles = slices()
        .matching("com.somoscuidadores.pv.(*)..")
        .should().beFreeOfCycles()
        .allowEmptyShould(true);

    /** Entre módulos solo se usan puertos de entrada y el modelo de dominio; {@code shared} es común a todos. */
    @ArchTest
    static final ArchRule modulesTalkOnlyThroughInputPortsAndDomain = classes()
        .that().resideInAPackage("com.somoscuidadores.pv..")
        .should(onlyUseOtherModulesThroughTheirPublicApi())
        .allowEmptyShould(true);

    private static ArchCondition<JavaClass> onlyUseOtherModulesThroughTheirPublicApi() {
        return new ArchCondition<>("use other modules only through application.port.input or domain") {
            @Override
            public void check(JavaClass origin, ConditionEvents events) {
                String from = module(origin.getPackageName());
                for (Dependency d : origin.getDirectDependenciesFromSelf()) {
                    JavaClass target = d.getTargetClass();
                    String to = module(target.getPackageName());
                    if (from == null || to == null || from.equals(to) || to.equals("shared")) {
                        continue;
                    }
                    String inner = target.getPackageName().substring((ROOT + to + ".").length());
                    boolean publicApi = inner.startsWith("application.port.input") || inner.startsWith("domain");
                    if (!publicApi) {
                        events.add(SimpleConditionEvent.violated(d, d.getDescription()));
                    }
                }
            }
        };
    }

    private static String module(String packageName) {
        Matcher m = MODULE.matcher(packageName + ".");
        return m.matches() ? m.group(1) : null;
    }
}
