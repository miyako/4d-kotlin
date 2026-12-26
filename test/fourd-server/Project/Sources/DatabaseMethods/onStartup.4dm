// Seed the fixture once, then start the web/REST server.
If (ds.Employees.all().length=0)
	Seed
End if

WEB SET OPTION(Web port ID; 19712)
WEB START SERVER
