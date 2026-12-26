# Real 4D REST server fixture

This is an actual 4D project (not the test double used by the reference-server
module). It exists to test the SDK against a real 4D web/REST server.

- Project: `Project/FourDRestServer.4DProject`
- REST base URL: `http://127.0.0.1:19712/rest`
- Data classes: `Employees` (`ID`, `firstName`, `lastName`, `salary`, computed
  `fullName`) and `Departments` (`ID`, `name`)
- Force login is enabled with a disposable authenticator: `admin` / `admin`.
  This is a test fixture only, not a production identity setup.

## Run

Use the full 4D application, not `tool4d`, because the web server is not available in
`tool4d`. On this machine:

```bash
"/Applications/4D 21.3 LTS (100719)/4D.app/Contents/MacOS/4D" \
  --headless \
  --project "$PWD/test/fourd-server/Project/FourDRestServer.4DProject" \
  --data "$PWD/test/fourd-server/Data/fourdserver.4DD" \
  --create-data
```

`--create-data` creates `Data/fourdserver.4DD` when needed; on later starts omit it
and reuse the existing file. The startup method seeds the fixture and starts the web
server on port 19712. If the server is already running, stop it before starting a
second instance. `--headless` requires an activated 4D license.

Run the SDK compatibility pass while the server is listening (foreground server in
another terminal):

```bash
cd test/fresh-consumer
FOURD_BASE_URL=http://127.0.0.1:19712 gradle real4dCheck
```

The fixture data is disposable. Delete `Data/` to recreate a clean database. Restart the
server between repeated live runs if the 4D REST session limit is reached; force-login
sessions normally expire after the server's idle timeout.
