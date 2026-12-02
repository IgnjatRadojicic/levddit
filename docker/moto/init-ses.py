import os

import boto3


# Moto refuses to send from an address it doesn't know, like real SES: register the sender, as Terraform does on AWS.
# Runs after init-sqs.py, which already waited for Moto to listen.
ses = boto3.client(
    "sesv2",
    endpoint_url="http://127.0.0.1:5000",
    region_name=os.getenv("AWS_DEFAULT_REGION", "eu-central-1"),
    aws_access_key_id="test",
    aws_secret_access_key="test",
)
ses.create_email_identity(EmailIdentity=os.getenv("NOTIFICATION_SENDER_EMAIL", "levddit@gmail.com"))
