package io.github.miyako.fourd.core

/** Marks a generated model as mapped to a 4D DataClass. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class FourDDataClass(val name: String)

/** Marks the property containing the entity primary key. */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.RUNTIME)
annotation class FourDKey

/** Marks the property containing the entity `__STAMP`. */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.RUNTIME)
annotation class FourDStamp

/** Marks a calculated/alias attribute as read-only. */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.RUNTIME)
annotation class FourDReadOnly
