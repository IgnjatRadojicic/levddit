variable "aws_region" {
  type        = string
  description = "Region for everything except CloudFront, which is global."
  default     = "eu-central-1"
}

variable "project" {
  type        = string
  description = "Name prefix for every resource. The apply role may only manage IAM resources named levddit-*."
  default     = "levddit"

  validation {
    condition     = var.project == "levddit"
    error_message = "The GitHub apply role's IAM permissions only cover names starting with levddit-."
  }
}

variable "environment" {
  type        = string
  description = "Environment name, used in tags. There is one AWS environment."
  default     = "dev"
}

variable "owner" {
  type        = string
  description = "Owner tag on every resource: who answers for this account."
  default     = "i.radojicic-int@levi9.com"
}

variable "db_instance_class" {
  type        = string
  description = "Instance class for the RDS Postgres instance."
  default     = "db.t4g.micro"
}

variable "db_allocated_storage_gb" {
  type        = number
  description = "Initial allocated storage in GiB for the RDS instance."
  default     = 20

  validation {
    condition     = var.db_allocated_storage_gb >= 20
    error_message = "RDS gp3 storage starts at 20 GiB, so the value must be at least 20."
  }
}

variable "image_tag" {
  type        = string
  description = "Full git SHA of the images to run, for all five services. Leave null to run the newest image in each ECR repository; set it only to pin a version, e.g. for a rollback."
  default     = null

  validation {
    condition     = var.image_tag == null || can(regex("^[0-9a-f]{40}$", var.image_tag))
    error_message = "image_tag must be a full git SHA (40 lowercase hex characters, as the image workflow tags images), never 'latest'."
  }
}

variable "custom_domain" {
  type        = string
  description = "Optional custom domain served by CloudFront, e.g. forum.example.com. Requires acm_certificate_arn. Null uses the CloudFront domain."
  default     = null

  validation {
    condition     = var.custom_domain == null || can(regex("^([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}$", var.custom_domain))
    error_message = "custom_domain must be a lowercase DNS name such as forum.example.com, without a scheme or path."
  }
}

variable "acm_certificate_arn" {
  type        = string
  description = "ARN of the ACM certificate that covers custom_domain. CloudFront only accepts certificates from us-east-1."
  default     = null

  validation {
    condition     = var.acm_certificate_arn == null || can(regex("^arn:aws:acm:us-east-1:[0-9]{12}:certificate/.+$", var.acm_certificate_arn))
    error_message = "acm_certificate_arn must be an ACM certificate ARN in us-east-1."
  }
}

variable "jwt_key_id" {
  type        = string
  description = "APP_JWT_KEY_ID for auth-service: the name of the signing key stored in the levddit/jwt-private-key secret."
  default     = "2026-11"
}

variable "admin_cdn_public_keys" {
  type        = map(string)
  description = "CloudFront admin signing public keys, as PEM strings keyed by stable names. Include old and new keys during rotation."

  validation {
    condition     = length(var.admin_cdn_public_keys) > 0 && length(var.admin_cdn_public_keys) <= 5 && alltrue([for name, pem in var.admin_cdn_public_keys : can(regex("^[a-zA-Z0-9_-]+$", name)) && can(regex("-----BEGIN PUBLIC KEY-----", pem))])
    error_message = "Provide one to five named PEM public keys; key names may contain letters, digits, underscores and hyphens."
  }
}

variable "admin_cdn_active_key" {
  type        = string
  description = "Name in admin_cdn_public_keys matching the private key in the admin CDN Secrets Manager secret."
}

variable "task_size" {
  type = object({
    cpu    = number
    memory = number
  })
  description = "Fargate size per task, in CPU units (1024 = 1 vCPU) and MiB. Same for all five services."
  default = {
    cpu    = 512
    memory = 1024
  }

  validation {
    condition     = contains([256, 512, 1024, 2048], var.task_size.cpu)
    error_message = "cpu must be 256, 512, 1024 or 2048; memory must be a pair Fargate allows for it."
  }
}

variable "log_retention_days" {
  type        = number
  description = "CloudWatch log retention per service."
  default     = 14

  validation {
    condition     = contains([1, 3, 5, 7, 14, 30, 60, 90], var.log_retention_days)
    error_message = "Use one of the retention values CloudWatch accepts (1, 3, 5, 7, 14, 30, 60, 90)."
  }
}

variable "notification_sender_email" {
  type        = string
  description = "The Gmail address notification emails are sent from, verified in SES by email (no DNS). Null creates no SES identities."
  default     = "levddit@gmail.com"

  # A verified address can't be DKIM-signed for its own domain, so receivers apply that domain's DMARC policy.
  # gmail.com's policy is none; levi9.com and proton.me quarantine. Change this check only together with a verified domain.
  validation {
    condition     = var.notification_sender_email == null || can(regex("^[a-z0-9._+-]+@gmail\\.com$", var.notification_sender_email))
    error_message = "notification_sender_email must be a lowercase @gmail.com address: without a verified domain, other senders land in spam."
  }
}

variable "ses_verified_recipients" {
  type        = set(string)
  description = "Addresses SES may deliver to while the account is in the SES sandbox. Each owner must click AWS's confirmation link once."
  default     = ["ignjatradojicic@gmail.com", "ivanovic.marina.003@gmail.com"]

  validation {
    condition     = alltrue([for address in var.ses_verified_recipients : can(regex("^[a-z0-9._+-]+@[a-z0-9.-]+\\.[a-z]{2,}$", address))])
    error_message = "Each recipient must be a lowercase email address (lowercase keeps one SES identity per address)."
  }
}

variable "office_hours" {
  type = object({
    enabled   = bool
    timezone  = string
    rds_start = string
    rds_stop  = string
    ecs_start = string
    ecs_stop  = string
    ecs_tasks = number
  })
  description = "When RDS and the ECS services run: weekdays, team office hours 08:30-18:00. RDS starts 15 minutes before the services (it needs 5-10 to come up) and stops 10 minutes after them. ecs_tasks is the task count per service while running."
  default = {
    enabled   = true
    timezone  = "Europe/Belgrade"
    rds_start = "cron(15 8 ? * MON-FRI *)"
    rds_stop  = "cron(10 18 ? * MON-FRI *)"
    ecs_start = "cron(30 8 ? * MON-FRI *)"
    ecs_stop  = "cron(0 18 ? * MON-FRI *)"
    ecs_tasks = 1
  }

  validation {
    condition = alltrue([
      for c in [var.office_hours.rds_start, var.office_hours.rds_stop, var.office_hours.ecs_start, var.office_hours.ecs_stop] :
      can(regex("^cron\\(.+\\)$", c))
    ])
    error_message = "All four times must be EventBridge Scheduler cron expressions, e.g. cron(30 8 ? * MON-FRI *)."
  }

  # auth-service keeps state per task (issue #139), so for now every service runs exactly one task.
  validation {
    condition     = var.office_hours.ecs_tasks == 1
    error_message = "ecs_tasks must be 1 until auth-service can run more than one task (issue #139)."
  }
}
