# incident-escalation

Camunda 8 **SaaS** proof of concept: incident acknowledgement and restoration deadlines expressed as BPMN boundary timers, three Java job workers, JSON policy and roster, and repeatable happy/breach scenarios.

This repository is public from its first commit. The implementation is being delivered through separate process, worker, and scenario branches with merge commits.

Proof of concept only. No frontend, application login, production paging, or database. Camunda SaaS still requires its own API credentials; secrets never belong in this repository.

## Build stages

1. Model the incident lifecycle and explain the timer decisions.
2. Implement three Java job workers and verify the policy and reporting behavior.
3. Add reproducible SaaS scenarios, CI, and the screen recording workflow.

Live SaaS deployment and the 90-second Operate recording require a configured Camunda SaaS cluster.
