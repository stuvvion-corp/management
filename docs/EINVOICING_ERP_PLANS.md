# Planes y entitlements de StuvFact y StuvERP

La migración `V26__entitlements_einvoicing_erp.sql` define el catálogo. **Los planes y sus precios los decide el negocio** y se crean con el flujo normal de planes (borrador → publicar); no se siembran aquí.

## Pasos a ejecutar en Management
1. Aplicar V26 (Flyway la ejecuta al arrancar).
2. Crear cuentas de servicio (`POST /api/v1/platform/service-accounts`): `stuvvion-stuvfact` (`appKey=stuvfact`) y `stuvvion-stuverp` (`appKey=stuverp`), ambas con scopes `entitlements:read usage:write`. El secreto se muestra una sola vez; guardarlo en el gestor de secretos del servicio.
3. Crear al menos un plan por app y publicarlo. Mínimo para operar:
   - StuvFact: `module.einvoicing=true`, `module.einvoicing_ec=true` (y `module.einvoicing_cl=true` si aplica), `einvoicing.documents.monthly=<N>`, `einvoicing.issuers.max=<N>`.
   - StuvERP: `module.erp=true`, `erp.companies.max=<N>`, `erp.users.max=<N>`.
4. Suscribir a la organización al plan (`entitlements.subscription`). Los clientes de las apps leen `GET /api/v1/organizations/{org}/entitlements?appKey=…` con su token de servicio.

## Contrato que usan las apps
`grants[].key` con `boolValue`/`intValue`. Facturación exige `module.einvoicing`; el ERP exige `module.erp`. Estado de suscripción operable: TRIAL, ACTIVE, PAST_DUE.
