# TestPlanIt for Jira Data Center

A P2 plugin for Jira Data Center 11.3 LTS that shows TestPlanIt test cases,
test runs, and exploratory sessions on Jira issues, plus an admin settings
page. The Data Center counterpart of the Forge app in `../forge-app`.

## Requirements

- Jira Data Center 11.3.x (Platform 8, `jakarta.*` namespace). Jira 10.3 exports
  only `javax.*`, so this build does not start there; the 0.1.x line covers 10.3.
- JDK 21 (matches the Jira 11.3 runtime), Maven 3.9+, pnpm (repo workspace)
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
is pinned to **6.0.2**, the version `platform-deps-8.3.39.pom` (Jira 11.3.15) declares.
The scanner's maven plugin writes a component index that the runtime bundled in Jira
reads, so the two versions must match: check Manage apps > System apps >
"Atlassian Spring Scanner Runtime" before changing it.

## Run a dev Jira

    mvn -f pom.xml com.atlassian.maven.plugins:jira-maven-plugin:9.12.5:run

First boot downloads Jira 11.3.15 and starts it on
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
by installing the built JAR on a real Jira 11.3 instance (see below).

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
