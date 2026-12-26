Class extends DataStoreImplementation

// This disposable test fixture accepts only the documented test credentials.
// A production project should validate against a Users table with password hashes.
exposed Function authentify($credentials : Object) -> $result : Boolean
	If ($credentials=Null)
		return False
	End if
	If ((String($credentials.name)="admin") & (String($credentials.password)="admin"))
		Session.setPrivileges(New object("roles"; "admin"))
		return True
	End if
	return False
