package io.github.miyako.fourd.rest

import io.github.miyako.fourd.core.FourDCapabilityRegistry
import io.github.miyako.fourd.core.RestCapability

/**
 * The 4D REST directive registry. Documentation is not proof: most entries begin
 * `verified = false` until checked against a real server and recorded in
 * compatibility/4d-rest.yaml.
 */
object FourDRestCapabilities {
    val directives: List<RestCapability> = listOf(
        RestCapability("\$filter"), RestCapability("\$orderby"), RestCapability("\$attributes"),
        RestCapability("\$skip"), RestCapability("\$top"), RestCapability("\$limit"),
        RestCapability("\$expand"), RestCapability("\$asArray"), RestCapability("\$compute"),
        RestCapability("\$distinct"), RestCapability("\$method"), RestCapability("\$atomic"),
        RestCapability("\$atOnce"), RestCapability("\$timeout"), RestCapability("\$savedfilter"),
        RestCapability("\$savedorderby"), RestCapability("\$querypath"), RestCapability("\$queryplan"),
        RestCapability("\$imageformat"), RestCapability("\$version"), RestCapability("\$binary"),
        RestCapability("\$rawPict"), RestCapability("\$clean"), RestCapability("\$lock"),
        RestCapability("\$params"), RestCapability("\$entityset"), RestCapability("\$upload"),
        RestCapability("\$catalog"), RestCapability("\$info"), RestCapability("\$singleton"),
        RestCapability("\$directory/login", notes = "Legacy authentication; deprecated by 4D 20 R6"),
    )

    val endpoints: List<RestCapability> = listOf(
        RestCapability("catalog"), RestCapability("catalog.all"), RestCapability("catalog.dataclass"),
        RestCapability("catalog.authentify"), RestCapability("info"), RestCapability("dataclass.query"),
        RestCapability("dataclass.entity.get"), RestCapability("entityset.get"),
        RestCapability("singleton.function"), RestCapability("dataclass.function"),
        RestCapability("entity.function"), RestCapability("upload"), RestCapability("attribute.operation"),
    )

    fun registry(): FourDCapabilityRegistry =
        FourDCapabilityRegistry(directives + endpoints)
}
