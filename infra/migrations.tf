# The CloudFront branch was started before develop's shared media bucket and per-service task roles landed.
# If state still holds the branch's original addresses, these blocks migrate it on the next apply instead of
# failing on a duplicate name or destroying a bucket that may hold images. Once that apply is done, this file
# can be deleted.

# The old role and the per-service role have the same AWS name (levddit-post-service-task). Move the state
# entry instead of asking AWS to create a second role with that name.
moved {
  from = aws_iam_role.post_service_task
  to   = aws_iam_role.ecs_task["post-service"]
}

# The old bucket may hold uploaded images. Keep it (and the settings that protect it) in AWS even though it is
# no longer managed; copy its objects to the media bucket, then remove the bucket by hand when it is empty.
removed {
  from = aws_s3_bucket.post_images

  lifecycle {
    destroy = false
  }
}

removed {
  from = aws_s3_bucket_public_access_block.post_images

  lifecycle {
    destroy = false
  }
}

removed {
  from = aws_s3_bucket_server_side_encryption_configuration.post_images

  lifecycle {
    destroy = false
  }
}

removed {
  from = aws_s3_bucket_lifecycle_configuration.post_images

  lifecycle {
    destroy = false
  }
}
