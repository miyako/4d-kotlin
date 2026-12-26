If (ds.Departments.all().length=0)
	var $department : cs.DepartmentsEntity
	$department:=ds.Departments.new()
	$department.name:="Sales"
	$department.save()
End if

If (ds.Employees.all().length=0)
	var $employee : cs.EmployeesEntity
	$employee:=ds.Employees.new()
	$employee.firstName:="John"
	$employee.lastName:="Doe"
	$employee.salary:=50000
	$employee.save()

	$employee:=ds.Employees.new()
	$employee.firstName:="Jane"
	$employee.lastName:="Smith"
	$employee.salary:=70000
	$employee.save()

	$employee:=ds.Employees.new()
	$employee.firstName:="Bob"
	$employee.lastName:="Brown"
	$employee.salary:=65000
	$employee.save()
End if
