# Timer decision record

## The clock belongs to the incident

Both deadlines are absolute UTC instants computed once by `classify`:

* `ack_deadline = reported_at + acknowledge target`
* `restore_deadline = reported_at + restore target`

Assignment, worker outages, escalation and late acknowledgement do not buy a fresh budget. A deadline already in the past becomes eligible to fire when its wait activates. The engine may process timers later under load; the report also compares source timestamps with deadlines.

## Why these two placements

The **interrupting acknowledgement boundary timer** attaches to the first `incident.ack` receive task. A timeout changes who is responsible for responding. It cancels only that first subscription, adds L2 without removing L1, logs the reason and opens another acknowledgement wait without a second timer. There is one escalation, not a paging loop.

The **interrupting restoration boundary timer** attaches to the first `incident.resolved` receive task. A timeout creates an obligation to notify stakeholders. That branch records a durable local notification artifact, then opens a new resolution wait without resetting the target. Interrupting this receive task makes notification precede final reporting even if resolution arrives while the notification worker is unavailable. Publishing with a nonzero TTL bridges the subscription gap.

The acknowledgement and resolution waits are in parallel inside an embedded subprocess. Otherwise an unacknowledged incident could never activate its MTTR timer. Resolution reaches a terminate end **inside this subprocess**: restoration cancels the obsolete acknowledgement wait and rejoins the outer process for metrics and report writing. An incident resolved without an acknowledgement therefore gets `time_to_acknowledge_seconds: null`, rather than a fabricated acknowledgement.

## Races and deliberate limitations

* At the exact deadline, engine ordering determines whether the message or timer wins. `ack_timer_fired` and `mttr_timer_fired` describe the path taken; timestamp-based target flags describe the measured outcome. These can differ.
* Published acknowledgement/resolution timestamps represent the source event, not worker observation time. The fake-alert script uses UTC on this machine. Production would require trustworthy clocks and event validation.
* A resolution timestamp earlier than an acknowledgement yields no valid TTA; the report identifies that anomaly.
* Late acknowledgement during escalation and early resolution during notification are buffered with a five-minute message TTL. Messages delayed longer than that can expire; no infinite replay or dead-letter recovery is included.
* MTTR notification is a local JSON artifact and log entry addressed to the roster's stakeholder group. No email or paging provider is called. Repeated jobs overwrite the same artifact atomically.
* The report worker runs immediately before the outer end event. Camunda 8 does not execute an arbitrary Java worker on a plain end event. Report failure keeps the process before the end instead of falsely claiming success.
* For one incident, `mttr_seconds` is elapsed time to restore. The statistical mean is computed across multiple reports outside this proof of concept.
* The static JSON roster has no timezone, rotation or holiday logic. Unknown services/severities fail visibly instead of silently falling back.
* This is a single local worker host proof of concept. Its filesystem is not a production notification outbox or shared report store.

## References

The decision above is specific to this incident policy. Execution semantics follow Camunda's [timer events](https://docs.camunda.io/docs/components/modeler/bpmn/timer-events/), [message events](https://docs.camunda.io/docs/components/modeler/bpmn/message-events/) and [terminate events](https://docs.camunda.io/docs/components/modeler/bpmn/terminate-events/) documentation.
