package com.dipxinh;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies module boundaries and architectural layering rules across all 11 Spring Modulith modules.
 *
 * <p>Layering notes:
 * <ul>
 *   <li>All modules enforce pure domain packages ({@code ..internal.domain..}) and web isolation from infrastructure.</li>
 *   <li>{@code support} and {@code reporting} enforce strict Hexagonal isolation ({@code application} does not depend on {@code infrastructure} or {@code web}).</li>
 *   <li>Transitional transactional modules ({@code booking}, {@code sales}, {@code operations}, {@code inventory}, {@code catalog}) use pragmatic layered Spring Data access behind focused services and domain policies.</li>
 * </ul>
 */
class ArchitectureTest {

    @Test
    void shouldVerifyModuleBoundaries() {
        var modules = ApplicationModules.of(DipXinhApplication.class);
        modules.verify();

        int count = 0;
        for (var ignored : modules) {
            count++;
        }

        assertEquals(11, count, "Expected 11 DịpXinh application modules");
    }

    @Test
    void shouldEnforceLayeringAndCodingRules() {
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
            .that().resideInAnyPackage(
                "..support.internal.application..",
                "..reporting.internal.application.."
            )
            .should().dependOnClassesThat().resideInAnyPackage(
                "..support.internal.infrastructure..",
                "..support.internal.web..",
                "..reporting.internal.infrastructure..",
                "..reporting.internal.web.controller.."
            )
            .allowEmptyShould(true)
            .check(classes);

        NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS
            .because("Production code must use SLF4J logging instead of System.out / System.err")
            .check(classes);
    }
}
