// Part 1 of 2: the ground Skyflow stands on in Azure. Run by setup.sh.
// It has no secrets, and it gives us the web address before the app exists (Stripe needs that).

param location string = resourceGroup().location

@description('Which GitHub repository may update the app: exactly this repository, exactly the main branch')
param githubSubject string

// Where the logs go. The daily limit makes sure logs can never use up the credits.
resource logs 'Microsoft.OperationalInsights/workspaces@2023-09-01' = {
  name: 'skyflow-logs'
  location: location
  properties: {
    sku: { name: 'PerGB2018' }
    retentionInDays: 30
    workspaceCapping: { dailyQuotaGb: json('0.1') }
  }
}

// The place container apps run in. Without visitors it costs nothing.
resource environment 'Microsoft.App/managedEnvironments@2026-07-01' = {
  name: 'skyflow-env'
  location: location
  properties: {
    environmentMode: 'WorkloadProfiles' // the default, 'Express', allows only one container per app; we have three
    appLogsConfiguration: {
      destination: 'log-analytics'
      logAnalyticsConfiguration: {
        customerId: logs.properties.customerId
        sharedKey: logs.listKeys().primarySharedKey
      }
    }
    workloadProfiles: [{ name: 'Consumption', workloadProfileType: 'Consumption' }]
  }
}

// An account for GitHub Actions, WITHOUT a password: GitHub proves who it is with a signed note
// (OIDC) that is valid for a few minutes, so there is no key that could leak.
resource deployer 'Microsoft.ManagedIdentity/userAssignedIdentities@2023-01-31' = {
  name: 'skyflow-github-deployer'
  location: location

  resource github 'federatedIdentityCredentials' = {
    name: 'github-main'
    properties: {
      issuer: 'https://token.actions.githubusercontent.com'
      subject: githubSubject
      audiences: ['api://AzureADTokenExchange']
    }
  }
}

// It may change container apps, only inside this resource group, and nothing else
var containerAppsContributor = '358470bc-b998-42bd-ab17-a7e34c199c0f'
resource permission 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(resourceGroup().id, deployer.id, containerAppsContributor)
  properties: {
    principalId: deployer.properties.principalId
    principalType: 'ServicePrincipal'
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', containerAppsContributor)
  }
}

output backendHost string = 'skyflow.${environment.properties.defaultDomain}'
output deployerClientId string = deployer.properties.clientId
