# TestPlanIt for Jira Data Center

A P2 plugin for Jira Data Center 10.3 LTS and 11.3 LTS that shows TestPlanIt test cases,
test runs, and exploratory sessions on Jira issues, plus an admin settings
page. The Data Center counterpart of the Forge app in `../forge-app`.

## Requirements

- Jira Data Center 10.3.x or 11.3.x. The same JAR runs on both (checked on
  10.3.13 and 11.3.15; see "One JAR for two Jira lines")
- JDK 21, Maven 3.9+, pnpm (repo workspace). The classes target Java 17, the
  runtime of Jira 10.3
- A TestPlanIt instance with a Jira integration API key
  (TestPlanIt: Admin > Integrations > Jira > generate API key)

## Build

    pnpm install
    pnpm run build:jira-dc        # from the repo root

The JAR lands in `target/testplanit-jira-dc-<version>.jar`.
Frontend bundles are built into `src/main/resources/frontend/` (gitignored)
by `frontend/` (webpack) and must exist before `mvn package` — the root
script handles the ordering.

`JAVA_HOME` must point at a JDK 21 (with Maven on `PATH`). `atlassian-spring-scanner`
is pinned to **5.1.0**, the runtime bundled in Jira 10.3.13. Its maven plugin writes a
component index that the runtime in Jira reads; the 6.0.2 runtime of Jira 11.3.15 reads
the same index. After changing the version, check that the plugin enables on both lines.

## One JAR for two Jira lines

Jira 10 exports only `javax.*` (JAX-RS, Servlet, Inject), Jira 11 only `jakarta.*`.
Only the REST resources and the admin servlet depend on these packages, so they are
packaged twice:

- the sources use `jakarta.*`; the build copies them, and their tests, to the package
  `io.testplanit.jira.platform7` with `javax.*` imports. The copy is generated into
  `target/`: edit only the original;
- `atlassian-plugin.xml` declares both sets of modules, and `<restrict>` enables one
  of them by Jira version;
- `PlatformBeans` registers the matching classes as Spring beans. Do not annotate them
  with `@Named` or `@Component`: Jira would try to load both variants and fail.

A new REST resource goes into the `rest` package and into the list in `PlatformBeans`.
Shared code uses Spring's `@Component` and constructor injection without `@Inject`.

## Run a dev Jira

    mvn -f pom.xml com.atlassian.maven.plugins:jira-maven-plugin:9.12.5:run

First boot downloads Jira 10.3.13 (add `-Djira.run.version=11.3.15` for the other
line) and starts it on
http://localhost:2990/jira (admin/admin, timebomb license). QuickReload is
enabled: re-run `pnpm run build:jira-dc` and the rebuilt JAR is picked up.

Note: unlike `mvn package`, `jira:run` additionally needs the legacy
`javax.transaction:jta:1.0.1B` artifact, which 404s from Maven Central,
packages.atlassian.com, and repo.jenkins-ci.org — it's only available from
the Atlassian Plugin SDK's seeded local Maven repository. To boot a local
dev instance, either install the
[Atlassian Plugin SDK](https://developer.atlassian.com/server/framework/atlassian-sdk/)
(which seeds that repo for you) or otherwise place `jta:1.0.1B` in your
local `~/.m2` yourself. Building the JAR and running the Java/frontend unit
tests (`mvn package`, `pnpm run build:jira-dc`) do not need it — only
`jira:run` does. Absent a local dev instance, runtime behavior is verified
by installing the built JAR on real Jira 10.3 and 11.3 instances (see below).

## Sign the JAR

UPM 8 (Jira 11 and later) checks the signature of every uploaded app by default.
A private build is signed with its own Ed25519 key, and the matching certificate
is placed in the truststore of the Jira instance. The commands follow Atlassian's
[OpenSSL guide](https://confluence.atlassian.com/upm/generating-app-signature-and-verification-certificate-using-openssl-1489470549.html)
and need OpenSSL 3.

Once, create the key and a self-signed certificate:

    openssl genpkey -algorithm ed25519 -out app-signing.key
    openssl req -x509 -new -key app-signing.key -days 700 -out app-signing.crt \
        -subj "/O=<organization>/CN=<name>" \
        -addext "basicConstraints=critical,CA:true" \
        -addext "keyUsage=critical,digitalSignature" \
        -addext "extendedKeyUsage=critical,codeSigning"

Keep `app-signing.key` out of the repository: whoever has it can sign an app that
the instance will accept.

For every build, sign the JAR:

    openssl pkeyutl -sign -inkey app-signing.key -rawin \
        -in target/testplanit-jira-dc-<version>.jar -out signature.bin
    openssl base64 -A -in signature.bin -out signature.txt

Once per Jira instance, copy `app-signing.crt` to `<jira-home>/upmconfig/truststore/`.
UPM requires that the Jira process can read the truststore but not write to it.
No restart is needed.

## Install on a real instance

Administration > Manage apps > Upload app > select the JAR and paste the contents
of `signature.txt` into the **Signature** field. Then open
**TestPlanIt Settings** in the admin sidebar, enter the TestPlanIt instance
URL and API key, and use **Test Connection** before saving.

## Architecture

- `src/main/java/io/testplanit/jira/` — REST resources (`/rest/testplanit/1.0`),
  PluginSettings-backed settings service, TestPlanIt HTTP client, admin servlet.
- `frontend/` — React bundles reusing `@testplanit/jira-panel-ui` (shared with
  the Forge app) through a small bridge abstraction (`src/dcBridge.js`).
- The plugin talks to TestPlanIt with the same API key header and endpoints as
  the Forge app; no TestPlanIt backend changes are required.
