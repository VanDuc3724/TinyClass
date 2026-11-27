import { spawn, spawnSync } from "node:child_process";
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { parseEnv } from "node:util";

const root = fileURLToPath(new URL("../../", import.meta.url));
const localEnv = new URL("../../.env", import.meta.url);
const defaults = existsSync(localEnv) ? parseEnv(readFileSync(localEnv, "utf8")) : {};
const password = process.env.TINYCLASS_TEST_DB_PASSWORD || defaults.TINYCLASS_TEST_DB_PASSWORD;
const port = process.env.TINYCLASS_TEST_DB_PORT || defaults.TINYCLASS_TEST_DB_PORT || "55433";
if (!password) throw new Error("Set TINYCLASS_TEST_DB_PASSWORD for the dedicated E2E database.");

// Connect exclusively to the Compose test service, and verify the database before resetting it.
const reset = spawnSync("docker", [
  "compose", "--profile", "test", "exec", "-T", "postgres-test",
  "psql", "-U", "tinyclass_test", "-d", "tinyclass_test", "-v", "ON_ERROR_STOP=1", "-c", `
    SET client_min_messages = warning;
    DO $$ BEGIN
      IF current_database() <> 'tinyclass_test' OR current_user <> 'tinyclass_test' THEN
        RAISE EXCEPTION 'Expected the dedicated test database';
      END IF;
      IF to_regclass('public.users') IS NOT NULL THEN
        TRUNCATE public.users, public.audit_events CASCADE;
      END IF;
      IF to_regclass('public.spring_session') IS NOT NULL THEN
        TRUNCATE public.spring_session CASCADE;
      END IF;
    END $$;
  `,
], { cwd: root, stdio: "inherit" });
if (reset.error) throw reset.error;
if (reset.status !== 0) throw new Error("Could not reset the dedicated E2E database.");

const mavenArgs = [
  "-B", "spring-boot:test-run",
  "-Dspring-boot.run.main-class=com.tinyclass.support.OAuthE2EApplication",
];
const windows = process.platform === "win32";
const useInstalledMaven = process.env.TINYCLASS_E2E_USE_SYSTEM_MAVEN === "true";
const mavenCommand = useInstalledMaven ? "mvn" : "./mvnw";
const command = windows ? "cmd.exe" : useInstalledMaven ? "mvn" : "sh";
const windowsMaven = useInstalledMaven ? "mvn.cmd" : String.raw`.\mvnw.cmd`;
const args = windows
  ? ["/d", "/c", windowsMaven, ...mavenArgs]
  : [...(useInstalledMaven ? [] : [mavenCommand]), ...mavenArgs];

const backend = spawn(command, args, {
  cwd: new URL("../", import.meta.url),
  stdio: "inherit",
  env: {
    ...process.env,
    SPRING_PROFILES_ACTIVE: "local,oauth-test",
    SPRING_DATASOURCE_URL: `jdbc:postgresql://127.0.0.1:${port}/tinyclass_test`,
    SPRING_DATASOURCE_USERNAME: "tinyclass_test",
    SPRING_DATASOURCE_PASSWORD: password,
    TINYCLASS_SETUP_KEY: "e2e-only-setup-key-0123456789-abcdef",
    TINYCLASS_SERVER_PORT: "18080",
    TINYCLASS_PUBLIC_URL: "http://127.0.0.1:5174",
    SPRING_MAIL_HOST: "127.0.0.1",
    SPRING_MAIL_PORT: "11026",
    TINYCLASS_MAIL_ENABLED: "true",
    TINYCLASS_MAIL_COOLDOWN_SECONDS: "0",
    TINYCLASS_AUTH_ATTEMPT_LIMIT: "200",
    TINYCLASS_AUTH_ACCOUNT_ATTEMPT_LIMIT: "200",
  },
});
backend.on("error", (error) => { throw error; });
backend.on("exit", (code) => { process.exitCode = code ?? 1; });
