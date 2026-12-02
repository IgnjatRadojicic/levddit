# Adopt the admin CDN secret already created through the AWS Console.
# This lookup reads metadata only; the private PEM stays in Secrets Manager.
# Remove both blocks after the import has been applied successfully.
data "aws_secretsmanager_secret" "existing_admin_cdn_private_key" {
  name = "${local.name}/admin-cdn-private-key"
}

import {
  to = aws_secretsmanager_secret.admin_cdn_private_key
  id = data.aws_secretsmanager_secret.existing_admin_cdn_private_key.arn
}
