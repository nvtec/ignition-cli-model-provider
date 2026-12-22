🌐 [Español](README.md) | **English**

# CLI Model Provider for Ignition 2027 Catalyst

> **Free and made for the Ignition community.** The module runs entirely on your own gateway. If you paste a token into the provider, Ignition stores it encrypted on your gateway, and it is never sent to the module's developer. Claude Code connects directly to Anthropic with your own account.

A module for **Ignition 2027** that adds a model provider type called **`CLI Model Provider`** to Catalyst.

Every Catalyst request (*Diagnostic Summary*, Designer assistance, *Agents*, etc.) is handled by running `claude -p` locally using your Claude subscription instead of a paid API key.

> **Disclaimer:** This is an independent community project. It is not affiliated with, endorsed by, or officially supported by Inductive Automation or Anthropic. Make sure you comply with your Claude subscription's terms of service when using it, including the [Claude Code credential use conditions](https://code.claude.com/docs/en/legal-and-compliance).

> **For development only:** this module is free and intended for development and test environments. **Do not use it in production.** Also read the [security warning](#security-warning-claude-program) about the **Claude program** field.

---

## Features

- **No API key:** uses your Claude Code session (`claude auth login`) or a token generated with `claude setup-token`.
- **Native Catalyst integration:** shows up as just another provider type under `Connections → Catalyst → Model Providers`.
- **Text and image support:** sends text and Base64 / *data URL* encoded images (PNG, JPEG, GIF and WebP, up to 20 images per request and 5 MB per image). For security reasons, external `http(s)` image links are **not** downloaded from the gateway.
- **Structured output and tools support:** works with JSON responses and Catalyst tool calls.

---

## Requirements

- **Ignition `2027.2.0-beta4`** (or compatible) with the **`Catalyst Core`** module installed.
- **Claude Code CLI** installed on the machine (Windows, Linux or macOS) or in the Docker image where the gateway runs.
- A Claude account with an active subscription. The free plan doesn't include Claude Code.
- Outbound HTTPS access from the gateway.

---

## Video: the module in action

[![Video of the module in action on YouTube](https://img.youtube.com/vi/KtuQa-3cAR8/hqdefault.jpg)](https://youtu.be/KtuQa-3cAR8?t=1495)

▶ [Watch on YouTube (starting at 24:55)](https://youtu.be/KtuQa-3cAR8?t=1495)

---

## Installation and usage

| Your gateway runs on | Where to install `claude` | How to authenticate it |
| --- | --- | --- |
| **Windows** | `C:\Users\<your-user>\.local\bin\claude.exe` | Claude Code session (simplest) or token |
| **Linux** | `/usr/bin/claude` or `/usr/local/bin/claude` | **Token** |
| **macOS** | `/opt/homebrew/bin/claude` or `/usr/local/bin/claude` | **Token** |
| **Docker** | Inside the Ignition image | **Token** (see [Ignition in Docker](#ignition-in-docker)) |

### Step 1: Install Claude Code (on the gateway machine)

Anthropic's official guide covers installation on every system and is kept up to date: **[Install Claude Code](https://code.claude.com/docs/en/setup)**. The notes below only cover what changes when you use it with Ignition.

> **Important:** the gateway usually runs as a service, under a different account than yours. It isn't enough for `claude` to work in your terminal: the service account must be able to run it too.

#### Windows

In PowerShell, as your regular user:

```powershell
irm https://claude.ai/install.ps1 | iex
```

Open a new terminal and check it:

```powershell
claude --version
```

It is usually installed at `C:\Users\<your-user>\.local\bin\claude.exe`, and the module looks for it there.

#### Linux

Use the [`apt`, `dnf` or `apk` package](https://code.claude.com/docs/en/setup#install-with-linux-package-managers) from the official guide, which installs it system-wide.

If you already used the native installer, it is at `~/.local/bin/claude`, inside your home folder, which the Ignition service usually can't enter. Copy it to a system path:

```bash
sudo install -m 755 "$(readlink -f ~/.local/bin/claude)" /usr/local/bin/claude
```

That copy doesn't update itself: run the command again whenever you update Claude Code.

Check that the service account can run it. The first line shows which user Ignition runs as; use it in the second:

```bash
ps -eo user,args | grep -i [i]gnition
sudo -u <ignition-user> claude --version
```

#### macOS

With [Homebrew](https://brew.sh):

```bash
brew install --cask claude-code
```

You can also use the native installer from the official guide. Either way, get the path in case you need to enter it in Step 4:

```bash
command -v claude
```

---

### Step 2: Authenticate Claude Code

Choose **one** of the two options.

#### Option A: OAuth token (recommended on Linux, macOS and Docker)

This is a long-lived token tied to your Claude subscription. **It is not an API key**, and it [lasts one year](https://code.claude.com/docs/en/authentication#generate-a-long-lived-token). It requires a Pro, Max, Ultra, Team or Enterprise plan.

1. On any computer with a browser and Claude Code installed (it doesn't have to be the gateway), open a terminal and run:

   ```bash
   claude setup-token
   ```

2. Your browser opens. Sign in with your Claude account and approve access.
3. Go back to the terminal and copy the whole token, with no spaces or line breaks. Claude Code **doesn't save it**: if you lose it, generate another one.
4. Paste it into the provider's **OAuth token** field in [Step 4](#step-4-create-the-provider-in-catalyst).

> **Treat it like a password.** Anyone who has it can use up your subscription. Don't commit it to a repository or share it in screenshots.

Write down the date you created it. Before it turns one year old, run `claude setup-token` again and replace it in the provider.

#### Option B: Claude Code session (simplest on Windows)

On the gateway machine, as the user who installed Claude Code:

```bash
claude auth login
claude auth status
```

`claude auth login` opens your browser so you can sign in. Then leave the **OAuth token** field empty: the module looks for that session.

- **Windows:** when the Ignition service runs as *Local System*, the module can use your user's session.
- **Linux:** this only works if Ignition runs as the same user who signed in, because the credentials file is private.
- **macOS:** the session is normally stored in your user's Keychain, and a gateway running under another account probably can't use it.

The session also expires. When it does, run `claude auth login` again.

---

### Step 3: Install the module in Ignition

1. Download the latest `.modl` file from the **Releases** section of this repository (or [build it yourself](#build-from-source)).
2. In the gateway web interface, go to **`Platform → Modules → Install`** and upload the `.modl` file.
3. The module is signed with a self-signed certificate. When the gateway shows the certificate trust screen, accept it. You don't need to change the gateway's security settings.
4. Restart the gateway once so Catalyst loads the new provider type.

---

### Step 4: Create the provider in Catalyst

1. Go to **`Connections → Catalyst → Model Providers → Create Model Provider`**.
2. Select the **`CLI Model Provider`** type and give it a name (for example, `Claude`).
3. Fill in the **Claude Code** section:

   | Field | What to enter |
   | --- | --- |
   | **Claude program** | Leave it empty so the module finds `claude`. If it can't, enter the full path **on the gateway machine**, not on the computer you're browsing from. |
   | **OAuth token** | If you use a token, choose **Embedded** and paste it; Ignition stores it encrypted. If you have a *Secret Provider*, you can use **Referenced**. If you use the Claude Code session, leave it as **None**. |

   **Claude program** examples:

   - Windows: `C:\Users\<your-user>\.local\bin\claude.exe`
   - Linux: `/usr/local/bin/claude`
   - macOS: `/opt/homebrew/bin/claude`

4. Save your changes.

#### Security warning: Claude program

> **The gateway runs whatever program you enter in this field.** The module only checks that the name ends in `claude`, `claude.exe` or `claude.cmd`; **it doesn't verify that it is the genuine Claude Code**. Another program with that name would run with the Ignition service's permissions and would receive the configured **OAuth token** and the content of Catalyst requests.

For this to happen, someone would need to be able to edit the provider and have that program on the gateway machine. To reduce the risk:

- Leave the field empty if the module finds `claude` on its own. If you fill it in, only use the path of a Claude Code installed from official sources.
- Limit who can edit the gateway configuration.
- Protect the file and its folder so that only trusted people can replace it.
- Run the Ignition service under an account without administrator privileges. On Windows, that account may not be able to read your user's session; in that case, use a token.

---

### Step 5: Use it in Catalyst

1. Go to **`Services → Catalyst → Settings`**.
2. Under **Default Provider**, choose your `Claude` provider, and under **Model** enter `sonnet` (or another one from your list).
3. Save your changes and try a *Diagnostic Summary* (for example, under *Database Connections*).

---

## Ignition in Docker

A container can't see the host's programs or session, and the Windows or macOS `claude` doesn't work inside a Linux container. The solution is to include Claude Code in the image and authenticate it with a token.

**1. Create a `Dockerfile`** based on the official Ignition image:

```dockerfile
ARG IGNITION_VERSION
FROM inductiveautomation/ignition:${IGNITION_VERSION}

USER root
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates curl \
 && install -d -m 0755 /etc/apt/keyrings \
 && curl -fsSL https://downloads.claude.ai/keys/claude-code.asc -o /etc/apt/keyrings/claude-code.asc \
 && echo "deb [signed-by=/etc/apt/keyrings/claude-code.asc] https://downloads.claude.ai/claude-code/apt/stable stable main" \
      > /etc/apt/sources.list.d/claude-code.list \
 && apt-get update \
 && apt-get install -y claude-code \
 && rm -rf /var/lib/apt/lists/*
USER ignition

# Stops the build if the Ignition user can't run claude
RUN claude --version
```

**2. Create a `docker-compose.yml`** in the same folder:

```yaml
services:
  gateway:
    build:
      context: .
      args:
        IGNITION_VERSION: "<ignition-2027-tag>"
    ports:
      - "8088:8088"
    volumes:
      - gw-data:/usr/local/bin/ignition/data

volumes:
  gw-data:
```

Replace `<ignition-2027-tag>` with an [official image tag](https://hub.docker.com/r/inductiveautomation/ignition/tags) compatible with the module (recommended 2027.2.0-beta4). If you already have a `compose` file, just replace `image:` with the `build:` block. Keep the data volume: it holds the module and the configuration.

**3. Build and start the gateway:**

```bash
docker compose up -d --build
docker compose exec gateway claude --version
```

**4. Continue with [Step 3](#step-3-install-the-module-in-ignition).** Get the token on your computer with `claude setup-token`, paste it into **OAuth token**, and leave **Claude program** empty.

To update Claude Code, rebuild the image:

```bash
docker compose build --no-cache
docker compose up -d
```

<details>
<summary>Alternative: pass the token as an environment variable</summary>

If **OAuth token** is empty, the module uses the gateway's `CLAUDE_CODE_OAUTH_TOKEN` variable. With a `.env` file that you keep out of the repository, add this to the service:

```yaml
    environment:
      CLAUDE_CODE_OAUTH_TOKEN: ${CLAUDE_CODE_OAUTH_TOKEN}
```

The value is visible to anyone who can run `docker inspect`, so the provider field is recommended.

</details>

---

## Troubleshooting

### `"Model provider unreachable"` or errors when responding

1. Check the gateway log and search for `CliModelProvider`:
   - **Windows:** usually `C:\Program Files\Inductive Automation\Ignition\logs\wrapper.log`
   - **Linux and macOS:** `<ignition>/logs/wrapper.log`
   - **Docker:** `docker compose logs gateway`
2. When the provider starts, the module logs which executable it uses and with which credentials. For example:
   ```text
   Model provider 'Claude' runs /usr/local/bin/claude with a setup-token
   ```
3. Depending on the message:

   | Message | What to do |
   | --- | --- |
   | `Cannot run program` / `Couldn't start Claude Code` | Claude Code isn't installed or the service account can't run it. Review [Step 1](#step-1-install-claude-code-on-the-gateway-machine) or enter the full path in **Claude program**. |
   | `no sign-in found` / `no sign-in file found` | There is no token or session the gateway can read. Generate a token and paste it into **OAuth token**. |
   | `Claude Code isn't signed in or its sign-in expired` | The token or session is invalid or has expired. Generate another token (copy all of it) or run `claude auth login` again. |
   | `has reached its usage limit` | Wait for the reset time shown or check your subscription usage. |
   | `Refused to pass ... to a batch file` | On Windows, you installed Claude Code with npm (`claude.cmd`). Point **Claude program** to the native `claude.exe` executable. |

### The **Claude program** and **OAuth token** fields don't appear

Check under **`Platform → Modules`** that you have version **1.0.8** or later, and restart the gateway after updating.

### `claude` works in my terminal but not in Ignition

The service runs under another account. On Linux, check the `sudo -u <ignition-user> claude --version` command from Step 1. Also make sure the gateway has outbound HTTPS access; if it uses a proxy or firewall, see the [Claude Code network requirements](https://code.claude.com/docs/en/network-config).

---

## Limitations and considerations

- Each response starts a `claude` process, so there is a latency of a few seconds per request.
- Only Base64 / *data URL* images are sent (PNG, JPEG, GIF, WebP); external web links to images are not downloaded.
- Usage counts directly against your Claude subscription limits.
- **Compatibility:** the current version has only been tested on Ignition `2027.2.0-beta4` (`requiredFrameworkVersion = 8`) and `com.inductiveautomation.catalyst.core`. Use on a real Linux or macOS gateway hasn't been confirmed yet; if you try it, please share the result in *Issues*.

---

## Build from source

If you fork the project and want to build the `.modl` yourself:

### Build prerequisites

- **JDK 25** (the `:core` subproject compiles with `--release 21`, and `:module` / `verifier` with `--release 25`).
- **Gradle 9.1 or later** (compatible with JDK 25) installed on your system (this repository doesn't include `gradlew`).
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
module/build/modl-out/CLI-Model-Provider.modl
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
| `-PkeyAlias="..."` | `KEY_ALIAS` | Key alias inside the keystore (default: `cli-model-provider`). |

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
