# The compiled React site, read only by CloudFront through OAC. The post-image bucket lives in media.tf
# (read and written by post-service only). Neither bucket is ever public.

resource "aws_s3_bucket" "frontend" {
  bucket = "${local.name}-frontend-${data.aws_caller_identity.current.account_id}"
  tags   = { Owner = local.owners.cloudfront }
}

resource "aws_s3_bucket_public_access_block" "frontend" {
  bucket                  = aws_s3_bucket.frontend.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "frontend" {
  bucket = aws_s3_bucket.frontend.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# A bad deploy can be rolled back by copying a noncurrent version back. Old versions are removed after 30
# days so every push to main doesn't make the bucket grow forever.
resource "aws_s3_bucket_versioning" "frontend" {
  bucket = aws_s3_bucket.frontend.id

  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "frontend" {
  bucket = aws_s3_bucket.frontend.id

  rule {
    id     = "expire-old-versions"
    status = "Enabled"

    filter {}

    # Keep old builds for 30 days so a bad deploy can be rolled back.
    noncurrent_version_expiration {
      noncurrent_days = 30
    }

    # Without this, deleting a versioned object only leaves a delete marker behind forever.
    expiration {
      expired_object_delete_marker = true
    }
  }

  # S3 rejects noncurrent-version actions until versioning is on; don't rely on graph order.
  depends_on = [aws_s3_bucket_versioning.frontend]
}

# OAC signs every CloudFront -> S3 request. This policy accepts only those signatures, and only for this
# distribution: the SourceArn condition stops a different distribution from using the same setup.
data "aws_iam_policy_document" "frontend_bucket" {
  statement {
    sid = "AllowCloudFrontRead"

    principals {
      type        = "Service"
      identifiers = ["cloudfront.amazonaws.com"]
    }

    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.frontend.arn}/*"]

    # Both conditions together: only this distribution, in this account, may read the bucket.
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

resource "aws_s3_bucket_policy" "frontend" {
  bucket = aws_s3_bucket.frontend.id
  policy = data.aws_iam_policy_document.frontend_bucket.json
}
