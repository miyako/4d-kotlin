package io.github.miyako.fourd.reference

internal object CatalogFixture {
    val CATALOG: String = """
        {
          "dataClasses": {
            "Employees": {
              "name": "Employees",
              "uri": "/rest/Employees",
              "dataURI": "/rest/Employees/{{__KEY}}",
              "key": [{"name": "ID"}],
              "attributes": {
                "ID": {"kind": "storage", "type": "long", "identifying": true},
                "firstName": {"kind": "storage", "type": "string"},
                "lastName": {"kind": "storage", "type": "string"},
                "salary": {"kind": "storage", "type": "number"},
                "fullName": {"kind": "calculated", "type": "string"},
                "department": {"kind": "relatedEntity", "type": "relatedEntity"}
              }
            },
            "Departments": {
              "name": "Departments",
              "uri": "/rest/Departments",
              "key": [{"name": "__KEY"}],
              "attributes": {
                "name": {"kind": "storage", "type": "string"}
              }
            }
          },
          "singletons": {}
        }
    """.trimIndent()
}
