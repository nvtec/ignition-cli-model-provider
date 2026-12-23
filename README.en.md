🌐 [Español](README.md) | **English**

# CLI Model Provider for Ignition 2027 Catalyst

> **Free and made for the Ignition community.** The module runs entirely on your own gateway. It uses the session you start in Claude Code with `claude auth login` and never sends your credentials to the module's developer. Claude Code connects directly to Anthropic with your own account.

A module for **Ignition 2027** that adds a model provider type called **`CLI Model Provider`** to Catalyst.

Every Catalyst request (*Diagnostic Summary*, Designer assistance, *Agents*, etc.) is handled by running `claude -p` locally using your Claude subscription instead of a paid API key.

> **Disclaimer:** This is an independent community project. It is not affiliated with, endorsed by, or officially supported by Inductive Automation or Anthropic. Make sure you comply with your Claude subscription's terms of service when using it, including the [Claude Code credential use conditions](https://code.claude.com/docs/en/legal-and-compliance).

> **For development only:** this module is free and intended for development and test environments. **Do not use it in production.** Also read the [security warning](#security-warning-claude-program) about the **Claude program** field.

---

## Features

- **No API key:** uses the Claude Code session you start with `claude auth login`.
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

| Your gateway runs on | Where to install `claude` | Where to run `claude auth login` |
| --- | --- | --- |
| **Windows** | `C:\Users\<your-user>\.local\bin\claude.exe` | In your terminal, as your own user |
| **Linux** | `/usr/bin/claude` or `/usr/local/bin/claude` | In the terminal, as the user that runs Ignition |
| **macOS** | `/opt/homebrew/bin/claude` or `/usr/local/bin/claude` | In the terminal, as the user that runs Ignition |
| **Docker** | Inside the Ignition image | Inside the container (see [Ignition in Docker](#ignition-in-docker)) |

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

### Step 2: Sign in to Claude Code

You need a Claude plan that includes Claude Code. Sign in **on the gateway machine** with `claude auth login`. Your browser opens so you can approve access; if it doesn't, copy the address shown in the terminal into your browser and, if you get a code, paste it into the terminal.

#### Windows

In PowerShell, as the user who installed Claude Code:

```powershell
claude auth login
claude auth status
```

When the Ignition service runs as *Local System*, the module can use your user's session.

#### Linux and macOS

Sign in as **the same user that runs Ignition**, because another user's session is private and the gateway can't read it:

```bash
sudo -H -u <ignition-user> claude auth login
sudo -H -u <ignition-user> claude auth status
```

To find out which user that is, use the `ps` command from [Step 1](#linux). If Ignition runs as your own user, run the commands without `sudo`.

#### Docker

Sign in inside the container, as explained in [Ignition in Docker](#ignition-in-docker).

#### When to repeat it

The session expires after a while. [`claude auth status --text`](https://code.claude.com/docs/en/authentication#check-when-a-stored-login-ends) may show the date. When it expires, run `claude auth login` again as the same user.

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
   | **Claude program (optional)** | Optional. Leave it empty so the module finds `claude`. If it can't, enter the full path **on the gateway machine**, not on the computer you're browsing from. |

   **Claude program** examples:

   - Windows: `C:\Users\<your-user>\.local\bin\claude.exe`
   - Linux: `/usr/local/bin/claude`
   - macOS: `/opt/homebrew/bin/claude`

4. You don't need to change anything under **Advanced**. Save your changes.

#### Security warning: Claude program

> **The gateway runs whatever program you enter in this field.** The module only checks that the name ends in `claude`, `claude.exe` or `claude.cmd`; **it doesn't verify that it is the genuine Claude Code**. Another program with that name would run with the Ignition service's permissions and would have access to your Claude Code session and the content of Catalyst requests.

For this to happen, someone would need to be able to edit the provider and have that program on the gateway machine. To reduce the risk:

- Leave the field empty if the module finds `claude` on its own. If you fill it in, only use the path of a Claude Code installed from official sources.
- Limit who can edit the gateway configuration.
- Protect the file and its folder so that only trusted people can replace it.
- Run the Ignition service under an account without administrator privileges. On Windows, that account may not be able to read your user's session; in that case, run `claude auth login` as that same account.

---

### Step 5: Use it in Catalyst

1. Go to **`Services → Catalyst → Settings`**.
2. Under **Default Provider**, choose your `Claude` provider, and under **Model** enter `sonnet` (or another one from your list).
3. Save your changes and try a *Diagnostic Summary* (for example, under *Database Connections*).

---

## Ignition in Docker

A container can't see the host's programs or session, and the Windows or macOS `claude` doesn't work inside a Linux container. The solution is to include Claude Code in the image and sign in inside the container.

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

# Folder where Claude Code stores the session
RUN mkdir -p /home/ignition/.claude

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
      - claude-session:/home/ignition/.claude

volumes:
  gw-data:
  claude-session:
```

Replace `<ignition-2027-tag>` with an [official image tag](https://hub.docker.com/r/inductiveautomation/ignition/tags) compatible with the module (recommended 2027.2.0-beta4). If you already have a `compose` file, replace `image:` with the `build:` block and add the `claude-session` volume. Keep the data volume too: it holds the module and the configuration.

**3. Build and start the gateway:**

```bash
docker compose up -d --build
docker compose exec gateway claude --version
```

**4. Sign in inside the container:**

```bash
docker compose exec gateway claude auth login
docker compose exec gateway claude auth status
```

Open the address shown in the terminal in your browser, approve access and, if you get a code, paste it into the terminal. The `claude-session` volume keeps the session when you recreate the container. It holds your credentials, so don't share it.

**5. Continue with [Step 3](#step-3-install-the-module-in-ignition)** and leave **Claude program** empty.

To update Claude Code, rebuild the image:

```bash
docker compose build --no-cache
docker compose up -d
```

---

## Troubleshooting

### `"Model provider unreachable"` or errors when responding

1. Check the gateway log and search for `CliModelProvider`:
   - **Windows:** usually `C:\Program Files\Inductive Automation\Ignition\logs\wrapper.log`
   - **Linux and macOS:** `<ignition>/logs/wrapper.log`
   - **Docker:** `docker compose logs gateway`
2. When the provider starts, the module logs which executable it uses and with which credentials. For example:
   ```text
   Model provider 'Claude' runs /usr/local/bin/claude with this account's own sign-in
   ```
3. Depending on the message:

   | Message | What to do |
   | --- | --- |
   | `Cannot run program` / `Couldn't start Claude Code` | Claude Code isn't installed or the service account can't run it. Review [Step 1](#step-1-install-claude-code-on-the-gateway-machine) or enter the full path in **Claude program**. |
   | `no sign-in found` / `no sign-in file found` | The gateway can't find a session it can read. Repeat [Step 2](#step-2-sign-in-to-claude-code) as the account that runs Ignition. On macOS, `no sign-in file found` can appear even if the session is in the Keychain. |
   | `Claude Code isn't signed in or its sign-in expired` | The session is invalid or has expired. Run `claude auth login` again. |
   | `has reached its usage limit` | Wait for the reset time shown or check your subscription usage. |
   | `Refused to pass ... to a batch file` | On Windows, you installed Claude Code with npm (`claude.cmd`). Point **Claude program** to the native `claude.exe` executable. |

### `claude` works in my terminal but not in Ignition

The service runs under another account. On Linux, check the `sudo -u <ignition-user> claude --version` command from Step 1. Also make sure the gateway has outbound HTTPS access; if it uses a proxy or firewall, see the [Claude Code network requirements](https://code.claude.com/docs/en/network-config).

### Last resort: OAuth token (not recommended)

> **We don't recommend this method.** Use `claude auth login`. Only try the token if you have checked everything above and the gateway still can't use your session. First, read the [Claude Code credential use conditions](https://code.claude.com/docs/en/legal-and-compliance).

1. On a computer with a browser and Claude Code, run `claude setup-token`, approve access and copy the whole token. It [lasts one year](https://code.claude.com/docs/en/authentication#generate-a-long-lived-token), and Claude Code doesn't save it.
2. Edit the provider and find **OAuth token** in the **Advanced** section. When you create a provider, open that section with the **Show Advanced** button.
3. Choose **Embedded**, paste the token and save. Ignition stores it encrypted on your gateway.

Treat it like a password: anyone who has it can use up your subscription. While a token is configured, the module uses it instead of your session. To go back to `claude auth login`, change the field to **None**.

---

## Limitations and considerations

- Each response starts a `claude` process, so there is a latency of a few seconds per request.
- Only Base64 / *data URL* images are sent (PNG, JPEG, GIF, WebP); external web links to images are not downloaded.
- Usage counts directly against your Claude subscription limits.
- **Compatibility:** the current version has only been tested on Ignition `2027.2.0-beta4` (`requiredFrameworkVersion = 8`) and `com.inductiveautomation.catalyst.core`. It has been used with `claude auth login` on Windows, Linux and Docker. Use on macOS hasn't been confirmed yet; if you try it, please share the result in *Issues*.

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
