🌐 [Español](README.md) | **English**

# "Claude Subscription (CLI)" Provider for Ignition 2027 Catalyst

A free module for **Ignition 2027** that adds a model provider type called **`Claude Subscription (CLI)`** to Catalyst.

Every Catalyst request (*Diagnostic Summary*, Designer assistance, *Agents*, etc.) is handled by running `claude -p` locally using your Claude subscription instead of a paid API key.

> **Disclaimer:** This is an independent community project. It is not affiliated with, endorsed by, or officially supported by Inductive Automation or Anthropic. Make sure you comply with your Claude subscription's terms of service when using it.

---

## Features

- **No API key:** uses your Claude Code session (`claude auth login`) or a token generated with `claude setup-token`.
- **Native Catalyst integration:** shows up as just another provider type under `Connections → Catalyst → Model Providers`.
- **Text and image support:** sends text and Base64 / *data URL* encoded images (PNG, JPEG, GIF and WebP, up to 20 images per request and 5 MB per image). For security reasons, external `http(s)` image links are **not** downloaded from the gateway.
- **Structured output and tools support:** works with JSON responses and Catalyst tool calls.

---

## Requirements

- **Ignition `2027.2.0-beta4`** (or compatible) with the **`Catalyst Core`** module installed.
- **Claude Code CLI** installed on the machine where the gateway runs.
- A Claude account with an active subscription.

---

## Video: the module in action

[![Video of the module in action on YouTube](https://img.youtube.com/vi/KtuQa-3cAR8/hqdefault.jpg)](https://youtu.be/KtuQa-3cAR8?t=1495)

▶ [Watch on YouTube (starting at 24:55)](https://youtu.be/KtuQa-3cAR8?t=1495)

---

## Installation and usage

### Step 1: Install Claude Code (on the gateway machine)

**Windows (PowerShell, regular user):**

```powershell
irm https://claude.ai/install.ps1 | iex
```

It is usually installed at `C:\Users\<your-user>\.local\bin\claude.exe`.

**Linux / macOS:**

See the official Claude Code installation docs, or make sure the `claude` binary is available on your `PATH` (or at `~/.local/bin/claude`).

Then sign in and check the status:

```bash
claude auth login
claude auth status
```

`claude auth login` will open your browser so you can sign in with your Claude account.

---

### Step 2: Install the module in Ignition

1. Download the `Claude-Subscription-Provider.modl` file from the **Releases** section of this repository (or [build it yourself](#build-from-source)).
2. In the gateway web interface, go to **`Platform → Modules → Install`** and upload the `.modl` file.
3. The module is signed with a self-signed certificate. When the gateway shows the certificate trust screen, accept it. You don't need to change the gateway's security settings.
4. Restart the gateway once so Catalyst loads the new provider type.

---

### Step 3: Create the provider in Catalyst

1. Go to **`Connections → Catalyst → Model Providers → Create Model Provider`**.
2. Select the **`Claude Subscription (CLI)`** type and give it a name (for example, `Claude`).

### Step 4: Use it in Catalyst

1. Go to **`Services → Catalyst → Settings`**.
2. Under **Default Provider**, choose your `Claude` provider, and under **Model** enter `sonnet` (or another one from your list).
3. Save your changes and try a *Diagnostic Summary* (for example, under *Database Connections*).


## Troubleshooting

### `"Model provider unreachable"` or errors when responding

1. Check the gateway log (`<ignition>/logs/wrapper.log`, on Windows usually `C:\Program Files\Inductive Automation\Ignition\logs\wrapper.log`) and search for `ClaudeSubscription`.
2. When the provider starts, the module logs which executable it uses and with which credentials:
   ```text
   Model provider 'Claude' runs <path-to-claude> with the Claude Code sign-in in <profile-folder>
   ```
3. Depending on the message:
   - **`Cannot run program` / `Couldn't start Claude Code`**: Claude Code isn't installed or the service can't find it. Enter the full path in **Claude program**.
   - **`no sign-in found`**: run `claude auth login` on the gateway machine or set an **OAuth token** with `claude setup-token`.
   - **Expired session / authentication error**: run `claude auth login` again (or generate a new token with `claude setup-token`).
   - **Usage limit reached**: wait for the reset time shown by Claude Code or check your subscription usage.
   - **Warning about `.cmd` / `.bat` on Windows**: if you installed Claude Code via npm (`claude.cmd`), point **Claude program** to the native `claude.exe` executable to avoid special-character restrictions in `cmd.exe`.

---

## Limitations and considerations

- Each response starts a `claude` process, so there is a latency of a few seconds per request.
- Only Base64 / *data URL* images are sent (PNG, JPEG, GIF, WebP); external web links to images are not downloaded.
- Usage counts directly against your Claude subscription limits.
- **Compatibility:** the current version has only been tested on Ignition `2027.2.0-beta4` (`requiredFrameworkVersion = 8`) and `com.inductiveautomation.catalyst.core`.

---

## Build from source

If you fork the project and want to build the `.modl` yourself:

### Build prerequisites

- **JDK 25** (the `:core` subproject compiles with `--release 21`, and `:module` / `verifier` with `--release 25`).
- **Gradle** installed on your system (this repository doesn't include `gradlew`).
- **Ignition 2027** installed locally with the **`Catalyst Core`** module (`user-lib/modules/Catalyst Core-module.modl`). The build compiles directly against the JARs from that installation (`lib/core/common`, `lib/core/gateway` and `Catalyst Core-module.modl`), with no need to download an additional SDK.

> For general documentation on developing and signing Ignition modules, see the [official Inductive Automation Ignition SDK documentation](https://docs.inductiveautomation.com/) and the [ignition-sdk-examples](https://github.com/inductiveautomation/ignition-sdk-examples) repository.

### Build, sign and verify

From the repository root:

```bash
gradle :module:build
```

Or, to automatically copy the result to `dist/`:

```bash
gradle distModule
```

The signed file is generated at:

```text
module/build/modl-out/Claude-Subscription-Provider.modl
```

The `:module:verifyModl` task validates the generated `.modl` using Ignition's own signature verifier (`ModuleUtil.verifyModuleSignatures`) and checks that the unsigned copy is rejected.

### Configurable properties (Gradle or environment variables)

You can customize the Ignition path and the signing certificate without editing `module/build.gradle`:

| Gradle property | Environment variable | Purpose |
| --- | --- | --- |
| `-PignitionHome="..."` | `IGNITION_HOME` | Ignition 2027 installation path (default: `C:/Program Files/Inductive Automation/Ignition` on Windows, `/Applications/Ignition` on macOS, `/usr/local/bin/ignition` on Linux). |
| `-PsigningOrganization="..."` | `SIGNING_ORGANIZATION` | Common name (`CN`) and organization (`O`) of the self-signed certificate shown when installing the module. |
| `-PkeystoreFile="..."` | `KEYSTORE_FILE` | Path to your own `.p12` file for signing the module. |
| `-PkeystorePassword="..."` | `KEYSTORE_PASSWORD` | Password for the `.p12` keystore (change it for your own releases). |
| `-PkeyAlias="..."` | `KEY_ALIAS` | Key alias inside the keystore (default: `claude-subscription`). |

Example:

```bash
gradle :module:build -PignitionHome="C:/Program Files/Inductive Automation/Ignition" -PsigningOrganization="My Organization" -PkeystorePassword="my-secure-password"
```

### Important note about module signing

- On the first build, the `signingKey` task generates a self-signed `.p12` file inside `module/signing/`.
- **Never commit `.p12` files or real passwords to a public repository** (they're already excluded in `.gitignore`).
- If you plan to publish updates from your own fork, **keep a private copy of your `.p12`** so you can keep signing new versions with the same certificate and Ignition recognizes them as updates to the same module.

---

## Project structure

```text
├── settings.gradle
├── build.gradle              # distModule helper task
├── core/                     # Core logic: running claude -p, models, limits, images and optional HTTP bridge
└── module/                   # Ignition 2027 Catalyst integration (GatewayHook, ExtensionPoint, ChatModel)
    ├── src/main/             # Module code and resources (.modl)
    └── src/verifier/         # Signature verifier against the local gateway
```

---

## License

Distributed under the **MIT** license. See the [`LICENSE`](LICENSE) file for details.
