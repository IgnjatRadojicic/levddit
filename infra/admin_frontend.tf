# Only the restricted CloudFront behavior can reach this bucket; the public behavior has a different origin.
resource "aws_s3_bucket" "admin_frontend" {
  bucket = "${local.name}-admin-frontend-${data.aws_caller_identity.current.account_id}"
  tags   = { Owner = local.owners.cloudfront }
}

resource "aws_s3_bucket_public_access_block" "admin_frontend" {
  bucket                  = aws_s3_bucket.admin_frontend.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "admin_frontend" {
  bucket = aws_s3_bucket.admin_frontend.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_versioning" "admin_frontend" {
  bucket = aws_s3_bucket.admin_frontend.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "admin_frontend" {
  bucket = aws_s3_bucket.admin_frontend.id
  rule {
    id     = "expire-old-versions"
    status = "Enabled"
    filter {}
    noncurrent_version_expiration {
      noncurrent_days = 30
    }
    expiration {
      expired_object_delete_marker = true
    }
  }
  depends_on = [aws_s3_bucket_versioning.admin_frontend]
}

data "aws_iam_policy_document" "admin_frontend_bucket" {
  statement {
    sid = "AllowCloudFrontRead"
    principals {
      type        = "Service"
      identifiers = ["cloudfront.amazonaws.com"]
    }
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.admin_frontend.arn}/admin-app/*"]
    condition {
      test     = "StringEquals"
      variable = "AWS:SourceArn"
      values   = [aws_cloudfront_distribution.app.arn]
    }
    condition {
      test     = "StringEquals"
      variable = "AWS:SourceAccount"
      values   = [data.aws_caller_identity.current.account_id]
    }
  }
}

resource "aws_s3_bucket_policy" "admin_frontend" {
  bucket = aws_s3_bucket.admin_frontend.id
  policy = data.aws_iam_policy_document.admin_frontend_bucket.json
}

# Public keys are safe to store in Terraform state. The private key never goes through Terraform.
resource "aws_cloudfront_public_key" "admin" {
  for_each    = var.admin_cdn_public_keys
  name        = "${local.name}-admin-${each.key}"
  comment     = "Admin frontend signing key ${each.key}"
  encoded_key = each.value
}

resource "aws_cloudfront_key_group" "admin" {
  name    = "${local.name}-admin"
  comment = "Trusted signing keys for the admin frontend"
  items   = [for key in aws_cloudfront_public_key.admin : key.id]
  lifecycle {
    precondition {
      condition     = contains(keys(var.admin_cdn_public_keys), var.admin_cdn_active_key)
      error_message = "admin_cdn_active_key must name a key in admin_cdn_public_keys."
    }
  }
}

# Routing changes the S3 key after behavior selection, so all SPA routes retain the restricted behavior.
resource "aws_cloudfront_function" "admin_spa_routing" {
  name    = "${local.name}-admin-spa-routing"
  runtime = "cloudfront-js-2.0"
  comment = "Admin SPA fallback within the restricted behavior"
  publish = true
  tags    = { Owner = local.owners.cloudfront }
  code    = <<-EOT
    function handler(event) {
      var uri = event.request.uri;
      var last = uri.substring(uri.lastIndexOf('/') + 1);
      if (last.indexOf('.') === -1) {
        event.request.uri = '/admin-app/index.html';
      }
      return event.request;
    }
  EOT
}

resource "aws_cloudfront_cache_policy" "admin_frontend" {
  name        = "${local.name}-admin-frontend"
  comment     = "Cache admin assets by URL while allowing origin cache headers"
  default_ttl = 0
  min_ttl     = 0
  max_ttl     = 86400

  parameters_in_cache_key_and_forwarded_to_origin {
    enable_accept_encoding_gzip   = true
    enable_accept_encoding_brotli = true

    cookies_config {
      cookie_behavior = "none"
    }
    headers_config {
      header_behavior = "none"
    }
    query_strings_config {
      query_string_behavior = "none"
    }
  }
}
