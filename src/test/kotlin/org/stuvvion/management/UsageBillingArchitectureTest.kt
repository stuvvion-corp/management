package org.stuvvion.management

import com.tngtech.archunit.core.importer.ImportOption
import com.tngtech.archunit.junit.AnalyzeClasses
import com.tngtech.archunit.junit.ArchTest
import com.tngtech.archunit.lang.ArchRule
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses

@AnalyzeClasses(packages = ["org.stuvvion.management"], importOptions = [ImportOption.DoNotIncludeTests::class])
class UsageBillingArchitectureTest {
    @ArchTest @JvmField
    val usageOnlyUsesOtherContextsThroughApi: ArchRule = noClasses().that().resideInAPackage("org.stuvvion.management.usage..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..billing..", "..plans.domain..", "..plans.application..", "..plans.adapter..",
            "..entitlements.domain..", "..entitlements.application..", "..entitlements.adapter..",
            "..organizations.domain..", "..organizations.application..", "..organizations.adapter..",
            "..catalog.domain..", "..catalog.application..", "..catalog.adapter..",
        )

    @ArchTest @JvmField
    val billingOnlyUsesOtherContextsThroughApi: ArchRule = noClasses().that().resideInAPackage("org.stuvvion.management.billing..")
        .should().dependOnClassesThat().resideInAnyPackage(
            "..plans.domain..", "..plans.application..", "..plans.adapter..",
            "..entitlements.domain..", "..entitlements.application..", "..entitlements.adapter..",
            "..usage.application..", "..usage.adapter..",
        )
}
