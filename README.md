# One Giky catalog lookup callback in Spring AI

This Spring AI 2.1.0 example exposes the documented get_model MCP method from [Giky API](https://gikyapi.com/) for one explicit catalog lookup. The application initializes the SDK client, allows one callback by exact name, verifies that its required slug is a string, and only invokes it with a validated model slug. The public client factory uses the documented Giky MCP origin without credentials.

Use JDK 21 or later and run:

    mvn test

The isolated fixtures use an actual Spring AI callback provider and the Java MCP SDK 2.2.0 HTTP transport against a loopback synthetic server. They verify no calls during discovery, one invocation of get_model, and no calls when the supplied slug is invalid or the input schema drifts. They use no model, generation or hosted MCP connection.

See [Giky API docs](https://gikyapi.com/docs/) for the current catalog and authenticated media operations.
