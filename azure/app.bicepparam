using './app.bicep'

// Read from setup.sh's environment, so no secret is ever written to a file
param databaseUrl = readEnvironmentVariable('DATABASE_URL')
param databaseUser = readEnvironmentVariable('DATABASE_USER')
param databasePassword = readEnvironmentVariable('DATABASE_PASSWORD')
param rabbitmqUrl = readEnvironmentVariable('RABBITMQ_URL')
param jwtSecret = readEnvironmentVariable('JWT_SECRET')
param stripeSecretKey = readEnvironmentVariable('STRIPE_SECRET_KEY')
param stripePublishableKey = readEnvironmentVariable('STRIPE_PUBLISHABLE_KEY')
param stripeWebhookSecret = readEnvironmentVariable('STRIPE_WEBHOOK_SECRET')
