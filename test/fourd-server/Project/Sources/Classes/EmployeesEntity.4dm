Class extends Entity

exposed Function get fullName($event : Object) -> $fullName : Text
	If (This.firstName=Null)
		$fullName:=This.lastName
	Else
		If (This.lastName=Null)
			$fullName:=This.firstName
		Else
			$fullName:=This.firstName+" "+This.lastName
		End if
	End if

exposed Function getFullName() -> $fullName : Text
	$fullName:=This.firstName+" "+This.lastName
