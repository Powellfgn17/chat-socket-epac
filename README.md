![](https://lh3.googleusercontent.com/-Zu1tFauo9r4/VuDuhO0cp_I/AAAAAAAAOHU/NqgaCg4tfso/s0/chat-socket-proj-banner.png)

[![Gitter chat](https://travis-ci.com/sontx/chat-socket.svg?branch=master)](https://travis-ci.com/sontx/chat-socket)

**chat-socket** is a simple chat application includes chat client and chat server.
Support multiple users, private chat, and personal status.
This project is based on TCP socket, multi-threading, JavaFx, Java Swing, Java serialization, and JSON.

<a href="https://youtu.be/tIEG-Q6liXw">
<img src="https://3.bp.blogspot.com/-4mgFXugXUps/WzcobCOOhOI/AAAAAAAAVOY/y9D8YMwETGUIrElK5rJy_XT2l_6iO1s7QCLcBGAs/s1600/client-friendlist.PNG">
</a>

## Prerequisites
To compile this project, you need to install these things:

- [jdk17](https://adoptium.net/temurin/releases/?version=17) or newer (JavaFX is **not** bundled with the JDK, it is pulled in by Maven)
- [maven](https://maven.apache.org/download.cgi)

The `keytool` command shipped with the JDK is used to generate the server certificate on the
first start; a JDK (not just a JRE) is therefore required to run the server.

## Installing
Build (binary files will be placed in the **target** directory):
```bash
mvn clean package
```
This produces both `target/chatsocket-1.0-SNAPSHOT.jar` and the runnable fat jar
`target/chatsocket-1.0-SNAPSHOT-jar-with-dependencies.jar`.

Run (will ask you for working mode):
```bash
mvn exec:java
```

JavaFX artifacts are selected by OS through Maven profiles (`javafx-linux`, `javafx-windows`, `javafx-mac`),
so the build also works on Windows and macOS. To cross-build for another OS, override the classifier:
```bash
mvn clean package -Djavafx.platform=win
```

## Usage
Both server and client are in **chatsocket-x.y-SNAPSHOT-jar-with-dependencies.jar** (to get this jar file you need to build this project).
1. Server app: `java -jar chatsocket.jar --mode=server`
2. Client app: `java -jar chatsocket.jar --mode=client`

App settings will be saved in **app.json** file
```json
{
  "modified" : 1580791811962,
  "settings" : [ {
    "key" : "client",
    "data" : {
      "serverIp" : "127.0.0.1",
      "serverPort" : 3393,
      "loggedUserName" : "sontx"
    }
  }, {
    "key" : "server",
    "data" : {
      "ip" : "127.0.0.1",
      "port" : 3393
    }
  } ]
}
``` 

### Server
The server needs to listen to an IP and a port number, other clients will connect to this address.
Fill up these boxes and click on **Start** button to start the server.

![](https://1.bp.blogspot.com/-kB7oA2W7bcc/WzcodYjgBtI/AAAAAAAAVOs/JBM-hmbCSoE9aWaZYSl77k0C0Ggm-kkZgCLcBGAs/s1600/server.PNG)

All users data will be saved in **user.json** file.
```json
[ {
  "id" : "7453f7f5105547179f0845cd03fe4eda",
  "username" : "sontx",
  "passwordHash" : "7c4a8d09ca3762af61e59520943dc26494f8941b",
  "profile" : {
    "displayName" : "Tran Xuan Son",
    "status" : "I'm just a beginner"
  }
} ]
```
### Client
1. Connect to the server.

![](https://3.bp.blogspot.com/-BfelkTjAyt0/WzcobEPCZ8I/AAAAAAAAVOc/NbLfhTq8yfYFisydCUs9KiessLw4w3P0ACLcBGAs/s1600/client-connection.PNG)

2. Then login with your account

![](https://4.bp.blogspot.com/-V-KG-eGL84Q/Wzcob9l9eII/AAAAAAAAVOg/3d5hNPowqdMVQSTa5MN7nwj-WgkO_k7dgCLcBGAs/s1600/client-login.PNG)

3. Or register a new one.

![](https://2.bp.blogspot.com/-j4opAkxDQPU/Wzcocwr_xPI/AAAAAAAAVOo/UYAr6J84gjIjYUwskm0oGJ3rBPda8ZWNwCLcBGAs/s1600/client-register.PNG)

4. Other users will be shown in your friend list.

![](https://3.bp.blogspot.com/-4mgFXugXUps/WzcobCOOhOI/AAAAAAAAVOY/y9D8YMwETGUIrElK5rJy_XT2l_6iO1s7QCLcBGAs/s1600/client-friendlist.PNG)

5. To update your userProfile, double-click to the avatar.

![](https://3.bp.blogspot.com/-CwPvtWoHAY4/WzcocQqJQAI/AAAAAAAAVOk/mfAu94v3EOwlxoqCxy8lYVmP593h_bXvQCLcBGAs/s1600/client-userProfile.PNG)

6. Double-click to any online friend to chat

![](https://1.bp.blogspot.com/-MrJ4UuYQk7Y/WzcobCL1rSI/AAAAAAAAVOU/1M8NUAGLMd8TqbU47dGvv--fFV0BYYENwCLcBGAs/s1600/client-chatting.PNG)

## Protocol
Client and server exchange length-prefixed JSON messages over TLS.

### Transport
- The channel is a TLS socket (server authentication). The server keeps its self-signed
  certificate in `server-keystore.p12`, generated with the JDK's `keytool` on first start
  (`$JAVA_HOME/bin/keytool`, or `keytool` from `PATH`). If no `keytool` can be found, the server
  refuses to start and displays the exact command to create the keystore by hand.
- The client pins the server certificate in `client-truststore.p12` on the first successful
  handshake, and refuses every later handshake presenting a different certificate. Delete that
  file to re-pin a new server certificate.
- Store passwords are never written to `app.json`. They are resolved, in order, from:
  1. the system property `-Dchatsocket.keystore.password` / `-Dchatsocket.truststore.password`
  2. the environment variable `CHATSOCKET_KEYSTORE_PASSWORD` / `CHATSOCKET_TRUSTSTORE_PASSWORD`
  3. a generated `<store>.pass` file, readable by the owner only (`chmod 600`)

### Framing
Each message is a 4-byte big-endian length prefix followed by exactly that many UTF-8 JSON bytes.
That framing keeps message boundaries stable whatever the message size, unlike a bare `read` into
a fixed buffer.

### Messages
A request carries a `code`; a response carries a `code` and the `requestCode` it answers. The
`extra` payload is typed by the short `extraType` name, never by a Java class name, so a peer
cannot make the other side instantiate an arbitrary class. Unknown types are ignored.

`extraType` values: `text`, `profile`, `profiles`, `chatMessage`, `loginInfo`, `registerInfo`,
`updatePassword`.

Login request:
```json
{ "code": "Login", "extraType": "loginInfo",
  "extra": { "username": "sontx", "password": "secret" } }
```
Login response:
```json
{ "code": "OK", "requestCode": "Login", "extraType": "profile",
  "extra": { "id": "7453f7f5105547179f0845cd03fe4eda", "displayName": "Tran Xuan Son",
             "status": "I'm just a beginner", "state": 0 } }
```
Failure (the `extra` is then a plain message):
```json
{ "code": "Fail", "requestCode": "Login", "extraType": "text",
  "extra": "Wrong username or password" }
```
Friend list response:
```json
{ "code": "OK", "requestCode": "FriendList", "extraType": "profiles",
  "extra": [ { "id": "a1b2...", "displayName": "Eve", "status": "away", "state": 0 } ] }
```
Chat message request:
```json
{ "code": "ChatMessage", "extraType": "chatMessage",
  "extra": { "whoId": "a1b2...", "content": "hello" } }
```

### Authentication
After the TLS handshake the connection is *not* authenticated. Only `Login` and `Register` are
accepted until a login succeeds: any other request is answered with `Fail` /
`"Authentication required"` and the connection is closed without ever reaching the business
handlers. A successful `Register` does not authenticate the connection. The server binds the
account to the connection on a successful login only.

The whole authentication phase is bounded to 120 seconds by default, so a client that connects
and then stays silent cannot hold a server thread: the connection is closed when the deadline is
reached. Override it with `-Dchatsocket.auth.timeoutMs=<milliseconds>`; the timeout only covers
the authentication phase, idle authenticated users are not disconnected.

### Files created at runtime
| File | Role |
| --- | --- |
| `app.json` | user settings (no secret) |
| `user.json` | server accounts |
| `server-keystore.p12` | server certificate and private key |
| `server-keystore.p12.pass` | generated keystore password (owner only) |
| `client-truststore.p12` | pinned server certificate |
| `client-truststore.p12.pass` | generated truststore password (owner only) |

`*.p12` and `*.pass` files are git-ignored.

## Tests
```bash
mvn test
```
The test suite covers the framing, the JSON wire format (including payload type handling), the TLS
setup and certificate pinning, the authentication rules and the authentication phase of a socket
worker. `mvn clean verify` runs them and builds the jars.

## Contributing
1. Fork it!
2. Create your feature branch: `git checkout -b my-new-feature`
3. Commit your changes: `git commit -am 'Add some feature'`
4. Push to the branch: `git push origin my-new-feature`
5. Submit a pull request :D

## Dependencies

 - [**commons-lang3**](https://commons.apache.org/proper/commons-lang/).
 - [**org.json**](https://github.com/stleary/JSON-java) (JSON objects on the wire).
 - [**jackson**](https://github.com/FasterXML/jackson) (core and databind).
 - [**commons-text**](https://commons.apache.org/proper/commons-text/)
 - [**commons-cli**](https://commons.apache.org/proper/commons-cli/)
 - [**lombok**](https://projectlombok.org/)
 - [**log4j**](https://logging.apache.org/log4j)
 - [**guava**](https://github.com/google/guava) 
 - [**javafx 21**](https://openjfx.io/) (OpenJFX base, graphics, controls and fxml, pulled from Maven Central
   with the OS classifier `linux`, `win` or `mac`)
 - [**junit 5**](https://junit.org/junit5/) (test scope only)
 - [**jdk 17+**](https://adoptium.net/temurin/releases/?version=17)

## Author
Developed by sontx:

 - Home: [www.code4bugs.com](https://code4bugs.com)
 - Email: <a href="mailto:xuanson33bk@gmail.com">xuanson33bk@gmail.com</a>
 - Twitter: [@sontx0](https://twitter.com/sontx0)

## License
[MIT](https://github.com/sontx/chat-socket/blob/master/LICENSE)
