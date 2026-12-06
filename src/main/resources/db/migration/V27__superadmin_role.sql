-- Adds the super-admin role (may approve its own four-eyes requests). Only an existing super admin can grant it afterwards.
ALTER TABLE adminauth.admin_user DROP CONSTRAINT admin_roles_valid;
ALTER TABLE adminauth.admin_user ADD CONSTRAINT admin_roles_valid
    CHECK (cardinality(roles) >= 1 AND roles <@ ARRAY['platform-superadmin','platform-admin','platform-billing','platform-support']);
