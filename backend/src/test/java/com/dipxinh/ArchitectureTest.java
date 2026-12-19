
package com.dipxinh;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ArchitectureTest {

    @Test
    void shouldVerifyModuleBoundaries() {
        var modules = ApplicationModules.of(DipXinhApplication.class);

        modules.verify();

        int count = 0;
        for (var module : modules) {
            System.out.println(module);
            count++;
        }

        assertEquals(11, count,
            "Expected 11 DịpXinh application modules");
    }

    @Test
    void shouldEnforceHexagonalLayerRules() {
        var classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.dipxinh");

        noClasses()
            .that().resideInAPackage("..internal.domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "org.springframework..",
                "jakarta.persistence..",
                "..internal.infrastructure..",
                "..internal.web.."
            )
            .allowEmptyShould(true)
            .check(classes);

        noClasses()
            .that().resideInAPackage("..internal.web..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "..internal.infrastructure.."
            )
            .allowEmptyShould(true)
            .check(classes);

        noClasses()
            .that().resideInAPackage("..support.internal.application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "..support.internal.infrastructure..",
                "..support.internal.web.."
            )
            .allowEmptyShould(true)
            .check(classes);
    }
}
