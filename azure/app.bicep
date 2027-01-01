// Part 2 of 2: the app. Run by setup.sh, which asks for the secrets.
//
// ONE app with three containers. They share one "localhost" and sleep and wake together.
// Only the backend's port 8080 can be reached from outside. gRPC (9090) and Redis can't.

param location string = resourceGroup().location
param imageTag string = 'latest'
param images string = 'ghcr.io/prishitapatel09/skyflow-airline'

@secure()
param databaseUrl string
@secure()
param databaseUser string
@secure()
param databasePassword string
@secure()
param rabbitmqUrl string
@secure()
param jwtSecret string
@secure()
param stripeSecretKey string
param stripePublishableKey string
@secure()
param stripeWebhookSecret string

resource environment 'Microsoft.App/managedEnvironments@2026-07-01' existing = {
  name: 'skyflow-env'
}

resource app 'Microsoft.App/containerApps@2026-07-01' = {
  name: 'skyflow'
  location: location
  properties: {
    environmentId: environment.id
    workloadProfileName: 'Consumption'
    configuration: {
      // An update starts next to the old version, which keeps working until the new one is ready
      activeRevisionsMode: 'Single'
      ingress: {
        external: true
        targetPort: 8080
        allowInsecure: false // HTTPS only
      }
      secrets: [
        { name: 'database-url', value: databaseUrl }
        { name: 'database-user', value: databaseUser }
        { name: 'database-password', value: databasePassword }
        { name: 'rabbitmq-url', value: rabbitmqUrl }
        { name: 'jwt-secret', value: jwtSecret }
        { name: 'stripe-secret-key', value: stripeSecretKey }
        { name: 'stripe-webhook-secret', value: stripeWebhookSecret }
      ]
    }
    template: {
      scale: {
        minReplicas: 0 // nobody visiting for 5 minutes = asleep
        maxReplicas: 1 // never more than one, however many visitors: protects the credits
        cooldownPeriod: 300
        rules: [{ name: 'visitors', http: { metadata: { concurrentRequests: '50' } } }]
      }
      containers: [
        {
          name: 'backend'
          image: '${images}/backend:${imageTag}'
          resources: { cpu: json('1.0'), memory: '2Gi' } // starting is the hard part: half a CPU takes 3-4x longer
          env: [
            { name: 'SPRING_DATASOURCE_URL', secretRef: 'database-url' }
            { name: 'SPRING_DATASOURCE_USERNAME', secretRef: 'database-user' }
            { name: 'SPRING_DATASOURCE_PASSWORD', secretRef: 'database-password' }
            { name: 'SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE', value: '5' }
            { name: 'SPRING_RABBITMQ_ADDRESSES', secretRef: 'rabbitmq-url' }
            { name: 'SKYFLOW_JWT_SECRET', secretRef: 'jwt-secret' }
            { name: 'SKYFLOW_COOKIE_SECURE', value: 'true' }
            { name: 'SKYFLOW_SITE_NAME', value: 'online' }
            { name: 'STRIPE_SECRET_KEY', secretRef: 'stripe-secret-key' }
            { name: 'STRIPE_PUBLISHABLE_KEY', value: stripePublishableKey }
            { name: 'STRIPE_WEBHOOK_SECRET', secretRef: 'stripe-webhook-secret' }
          ]
          probes: [
            {
              type: 'Startup'
              httpGet: { path: '/actuator/health/readiness', port: 8080 }
              periodSeconds: 1
              timeoutSeconds: 3
              failureThreshold: 240
            }
            {
              type: 'Readiness'
              httpGet: { path: '/actuator/health/readiness', port: 8080 }
              periodSeconds: 5
              timeoutSeconds: 3
            }
            {
              type: 'Liveness'
              httpGet: { path: '/actuator/health/liveness', port: 8080 }
              periodSeconds: 10
              timeoutSeconds: 3
            }
          ]
        }
        {
          name: 'email-service'
          image: '${images}/email-service:${imageTag}'
          resources: { cpu: json('0.25'), memory: '0.5Gi' }
          env: [
            { name: 'SPRING_RABBITMQ_ADDRESSES', secretRef: 'rabbitmq-url' }
            { name: 'SKYFLOW_EMAILS_ENABLED', value: 'false' } // needs our own domain, see docs/DEVELOPMENT.md
          ]
        }
        {
          name: 'redis'
          image: 'docker.io/library/redis:8-alpine'
          resources: { cpu: json('0.25'), memory: '0.5Gi' }
          args: ['redis-server', '--save', '', '--appendonly', 'no'] // only a cache: gone after a nap, and that's fine
        }
      ]
    }
  }
}
