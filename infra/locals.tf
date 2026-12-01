locals {
  # Prefix for resource names. The apply role may only manage IAM resources named levddit-*.
  name = var.project
  owners = {

    # network, rds, ecr, ecs... added as each part lands
    alb             = "r.trajkovski-int@levi9.com"
    ecs_iam         = "a.dejanovic-int@levi9.com"
    media           = "a.dejanovic-int@levi9.com"
    ecs             = "i.radojicic-int@levi9.com"
    schedule        = "i.radojicic-int@levi9.com"
    rds             = "ma.ivanovic-int@levi9.com"
    cloudfront      = "ma.ivanovic-int@levi9.com"
    bootstrap_admin = "i.radojicic-int@levi9.com"
    notifications   = "i.radojicic-int@levi9.com"
    # Other resource owners are added as each part lands.
  }
  # The backend services: the list every per-service resource loops over. Names match the module folders and
  # docker-compose service names; ports match each Dockerfile's EXPOSE. The gateway is the only one behind the ALB
  # and the only one without a Service Connect name; ecs.tf gives it its own service resource.
  # deploy = false adds a service in two steps: its ECR repository and task role exist first, so the image workflow
  # can push the first image; anything that needs that image (task definition, ECS service, schedules) waits until
  # deploy is true. A task definition can't be planned against an empty repository.
  services = {
    gateway              = { port = 8080, deploy = true }
    auth-service         = { port = 8081, deploy = true }
    community-service    = { port = 8082, deploy = true }
    post-service         = { port = 8083, deploy = true }
    notification-service = { port = 8084, deploy = false }
  }
  # The services that run on ECS: everything with an image to run.
  deployed_services = { for service, settings in local.services : service => settings if settings.deploy }
  # Paths CloudFront sends to the ALB; everything else is served from the frontend bucket. /api* also
  # covers /api-docs. Swagger paths (/swagger-ui, /v3/api-docs) are deliberately absent: nginx.conf and
  # vite.config.ts proxy them for local development only, and Swagger is not exposed in production.
  gateway_paths = [
    "/api*",
    "/oauth2*",
    "/login/oauth2*",
    "/connect*",
    "/.well-known*",
    "/logout",
  ]
  # Stable IDs of AWS-managed CloudFront policies (AWS docs: "Use managed cache policies" and
  # "Use managed origin request policies"). Published and immutable, so no data source lookup is needed.
  cloudfront_managed_policies = {
    caching_disabled       = "4135ea2d-6df8-44a3-9df3-4b5a84be39ad"
    caching_optimized      = "658327ea-f89d-4fab-a63d-7e88639e58f6"
    all_viewer_except_host = "b689b0a8-53d0-40ab-baf2-68738e2966ac"
  }
}
