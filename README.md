# jtrmoy Admin Panel (GitHub Pages, no server)

A static web page that manages who can sign in to the **jtrmoy** Chrome extension. It needs no server: the user list is the file `users.json` in this repository, and the extension reads it from GitHub Pages.

Passwords are never stored. Every account holds only a salted PBKDF2-SHA-256 hash (100,000 iterations, random 16-byte salt). Anyone can read a public repository, but the hashes do not reveal the passwords.

## Files

| File | Purpose |
| --- | --- |
| index.html, admin.css, admin.js | The Admin Panel web page |
| users.json | The user list (salted hashes only). Seeded with the administrator account 01931626310 |
| .nojekyll | Tells GitHub Pages to publish the files as they are |

## Publish on GitHub Pages (about 1 minute)

1. Sign in to GitHub as **jtrmoy** and create a new **public** repository named **jtrmoy-admin** (GitHub Pages on a free account needs a public repository).
2. On the empty repository page click **uploading an existing file**, drag in all files from this folder (index.html, admin.css, admin.js, users.json, .nojekyll, README.md) and click **Commit changes**. The files must be at the top level of the repository, not inside a subfolder.
3. Open **Settings**, then **Pages**. Under **Build and deployment** choose **Deploy from a branch**, branch **main**, folder **/ (root)**, and click **Save**.
4. After about a minute the panel is at https://jtrmoy.github.io/jtrmoy-admin/ and the user list at https://jtrmoy.github.io/jtrmoy-admin/users.json

If you use a different repository name, set the matching users.json address in the extension under Options, then Security, then Connection, or in extension/shared/config.js (DEFAULT_USERS_URL) before you distribute it.

## Use the panel

1. Open the panel address and sign in with the administrator Login ID and Password.
2. Optional, for saving straight from the panel: create a GitHub fine-grained token.
   - GitHub, then Settings, then Developer settings, then Fine-grained tokens, then Generate new token. Under Repository access choose **Only select repositories** and pick jtrmoy-admin.
   - Under Permissions set **Contents: Read and write**, generate the token, and paste it into the **GitHub connection** box. Click **Save connection**, then **Test connection**.
   - The token stays only in your own browser (localStorage). Never commit it to the repository.
3. Add users, enable or disable them, edit names, roles, expiry dates, reset passwords, or delete users. Each change is committed to users.json and the panel shows **Saved to GitHub (live in ~30-60s)**.
4. Without a token, make the changes, click **Download users.json**, then on GitHub open the repository, choose **Add file**, then **Upload files**, and upload the downloaded users.json to replace the old one.

The panel will not let you delete, disable, demote or expire the last active administrator.

## How the extension checks access

The extension downloads users.json with a cache-busting query when a user signs in, every time the popup or settings page opens, and before every autofill. It checks the password against the salted hash in the browser and requires the account to be active and not expired. A disabled, deleted or expired account is locked out at the next check. If users.json cannot be reached, the extension locks until it can be checked again.

Note: GitHub Pages can keep a cached copy of users.json for a short time, so a change can take up to about a minute (occasionally a few minutes) to reach every user.
