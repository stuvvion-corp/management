package org.stuvvion.management

import com.tngtech.archunit.base.DescribedPredicate.not
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage
import com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage
import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["org.stuvvion.management"], importOptions = [ImportOption.DoNotIncludeTests::class])
class ArchitectureTest {

    @ArchTest
    @JvmField
    val domainHasNoFrameworkOrOuterLayers: ArchRule = noClasses().that().resideInAPackage("..domain..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "org.springframework..", "jakarta..", "io.r2dbc..", "..application..", "..adapter..",
        )

    @ArchTest
    @JvmField
    val applicationHasNoFrameworkOrAdapters: ArchRule = noClasses().that().resideInAPackage("..application..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "org.springframework..", "jakarta..", "io.r2dbc..", "..adapter..",
        )

    @ArchTest
    @JvmField
    val inboundAdaptersDoNotTouchOutboundAdapters: ArchRule = noClasses().that().resideInAPackage("..adapter.input..")
        .should().dependOnClassesThat().resideInAnyPackage("..adapter.output..", "..port.output..")

    @ArchTest
    @JvmField
    val outboundAdaptersDoNotTouchInboundAdapters: ArchRule = noClasses().that().resideInAPackage("..adapter.output..")
        .should().dependOnClassesThat().resideInAPackage("..adapter.input..")

    @ArchTest
    @JvmField
    val organizationsOnlyUseAuditApi: ArchRule = noClasses().that().resideInAPackage("..organizations..")
        .should().dependOnClassesThat(resideInAPackage("..audit..").and(not(resideInAPackage("..audit.api.."))))

    @ArchTest
    @JvmField
    val catalogIsIndependent: ArchRule = noClasses().that().resideInAPackage("..catalog..")
        .should().dependOnClassesThat().resideInAnyPackage("..organizations..", "..audit..")

    @ArchTest
    @JvmField
    val noCyclicShortcuts: ArchRule = noClasses().that().resideInAPackage("..audit..")
        .should().dependOnClassesThat().resideInAnyPackage("..organizations..", "..catalog..")

    @ArchTest
    @JvmField
    val plansOnlyUseOtherContextsThroughApi: ArchRule = noClasses().that().resideInAPackage("..plans..")
        .should().dependOnClassesThat(
            resideInAnyPackage("..organizations..", "..catalog..", "..audit..", "..entitlements..")
                .and(not(resideInAPackage("..api.."))),
        )

    @ArchTest
    @JvmField
    val entitlementsOnlyUseOtherContextsThroughApi: ArchRule = noClasses().that().resideInAPackage("..entitlements..")
        .should().dependOnClassesThat(
            resideInAnyPackage("..organizations..", "..catalog..", "..audit..", "..plans..")
                .and(not(resideInAPackage("..api.."))),
        )

    @ArchTest
    @JvmField
    val coreContextsDoNotKnowPlansOrEntitlements: ArchRule = noClasses()
        .that().resideInAnyPackage("..organizations..", "..catalog..", "..audit..")
        .should().dependOnClassesThat().resideInAnyPackage("..plans..", "..entitlements..")
}
