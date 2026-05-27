Context handoff from another Claude session — TB CE 4.1 notification recipient resolution bug

Goal: Find why TB CE 4.1's notification recipient filter Users of the entity owner doesn't resolve to customer users when a Device entity is assigned to a customer.

Instance: ThingsBoard CE v4.1.0 at https://iot.eviqtech.com. Source forked from gomathims/tb-sss.

What's confirmed working:

Firebase service account creds configured at sys admin level → mobile push delivery works end-to-end via FCM.
Per-user notification settings matrix shows Web/Email/Mobile App columns; all checked by default for Device activity.
Tenant admin: receives mobile push correctly via any recipient filter.
Customer user: receives mobile push correctly when recipient = User list (explicit user).
What's broken:

Customer user does NOT receive mobile push when recipient uses filter Users of the entity owner or Users of the affected customer — even though:
The trigger device is confirmed assigned to a specific Customer in TB UI.
The test user is confirmed as a Customer user of that same Customer.
The same customer user, on the same physical device with the same FCM token, does receive pushes when added to an explicit User list target.
When old + new rules both enabled → both fire (2 inbox entries), confirming the rule itself triggers. When only new rule enabled → inbox still receives for tenant admin recipients but customer-user mobile delivery doesn't happen.
Sent tab in TB UI shows nothing for rule-triggered dispatches (only manual sends appear there) — may be a separate UI display issue.
Hypothesis to verify in TB server code:

For Device entity, NotificationTargetsResolver (or equivalent) may resolve "entity owner" as the Tenant rather than the Customer, ignoring device.customerId.
OR the resolver returns customer users correctly, but downstream mobile-delivery routing has a customer-user-specific permission check that fails silently.
OR the per-user notification setting fallback differs for customer users vs tenant admins.
Where to look: Likely classes in application / dao modules — search for:

NotificationTargetType, UserFilter, USERS_OF_ENTITY_OWNER enum or string
DefaultMobileAppNotificationDeliveryMethod or similar — find where mobile sessions are looked up per recipient
NotificationProcessingContext and recipient resolution flow
Reference symptom: "User doesn't use the mobile app" error appears in the Sent failure popup for manual sends — when shown, that text comes from the mobile delivery method failing to find an active mobile session for a resolved recipient. For the rule-triggered case, the same error may be silently swallowed.