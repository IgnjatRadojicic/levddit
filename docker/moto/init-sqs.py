import json
import os
import socket
import time

import boto3


HOST = "127.0.0.1"
PORT = 5000
REGION = os.getenv("AWS_DEFAULT_REGION", "eu-central-1")
QUEUE_NAME = os.getenv("NOTIFICATION_QUEUE_NAME", "levddit-notifications")
DLQ_NAME = os.getenv("NOTIFICATION_DLQ_NAME", "levddit-notifications-dlq")


def wait_for_moto():
    deadline = time.monotonic() + 60
    while time.monotonic() < deadline:
        try:
            with socket.create_connection((HOST, PORT), timeout=1):
                return
        except OSError:
            time.sleep(1)
    raise TimeoutError("Moto did not start listening on port 5000 within 60 seconds")


def main():
    wait_for_moto()
    sqs = boto3.client(
        "sqs",
        endpoint_url=f"http://{HOST}:{PORT}",
        region_name=REGION,
        aws_access_key_id="test",
        aws_secret_access_key="test",
    )

    dlq_url = sqs.create_queue(
        QueueName=DLQ_NAME,
        Attributes={"MessageRetentionPeriod": "1209600"},
    )["QueueUrl"]
    dlq_arn = sqs.get_queue_attributes(
        QueueUrl=dlq_url,
        AttributeNames=["QueueArn"],
    )["Attributes"]["QueueArn"]
    sqs.create_queue(
        QueueName=QUEUE_NAME,
        Attributes={
            "RedrivePolicy": json.dumps(
                {"deadLetterTargetArn": dlq_arn, "maxReceiveCount": "5"}
            ),
            "MessageRetentionPeriod": "345600",
            "ReceiveMessageWaitTimeSeconds": "20",
            "VisibilityTimeout": "60",
        },
    )


if __name__ == "__main__":
    main()
