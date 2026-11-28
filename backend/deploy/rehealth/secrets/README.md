# Runtime secrets

Create the files declared by `docker-compose.yml` immediately before deployment.
This directory is ignored except for this document. Never commit secret values.
Production secret files must be supplied by the deployment secret manager with
owner-only permissions and rotated independently of the image release.

Required filenames are the keys under the Compose top-level `secrets` section.
`vision_provider_credential` is the server-only key used for photo food/OCR analysis;
it must never be copied into Android configuration or logs.

The Nacos signing key and server identity are distinct from its user accounts.
Provision the seed account with write access in the deployment namespace and the
Java services' account with config read and discovery permissions. Place their
usernames and passwords in the corresponding `nacos_seed_*` and `nacos_client_*`
files. Nacos keeps its user and configuration state in `nacos-data`.

Jeecg uses `internal_service_credential` to verify the same mounted credential
used by Device Service. A configured file that cannot be read never falls back
to inline credentials. `wechat_app_id`, `wechat_app_secret`, `viomi_app_id`,
`viomi_app_key` and `viomi_plan_encryption_secret` are mounted only in Jeecg.
Local development may use empty provider files for features it does not exercise.

Alibaba Cloud Phone Number Verification Service uses two dedicated server-only files:

- `aliyun_sms_access_key_id`
- `aliyun_sms_access_key_secret`

Each file contains exactly one credential value with no quotes. Use a dedicated RAM
user allowed only to call `dypns:SendSmsVerifyCode` and `dypns:CheckSmsVerifyCode`;
never reuse the OSS credential or copy either value into
`.env`, Android configuration, logs, or tracked YAML.
