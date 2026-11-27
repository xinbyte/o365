-- Idempotent upgrade for existing 2.0.x H2 databases baselined at V1.
alter table ta_job alter column error set data type CLOB;
alter table ta_job alter column payload set data type CLOB;
alter table ta_job alter column result set data type CLOB;

alter table ta_audit_event alter column detail set data type varchar(1000);
alter table ta_app_rpt alter column secret_id set data type varchar(1024);
alter table ta_office_info alter column passwd set data type varchar(1024);
alter table ta_office_info alter column secret_id set data type varchar(1024);
alter table ta_office_info alter column license_usage_sku_ids set data type varchar(2000);
alter table ta_user alter column wrapped_dek set data type varchar(512);

create index if not exists idx_ta_app_rpt_tenant_id on ta_app_rpt (tenant_id);
create index if not exists idx_ta_audit_created_at on ta_audit_event (created_at);
create index if not exists idx_ta_audit_tenant_created on ta_audit_event (tenant_id, created_at);
create index if not exists idx_ta_invite_seq_start on ta_invite_info (seq_no, start_dt);
create index if not exists idx_ta_job_created_at on ta_job (created_at);
create index if not exists idx_ta_job_tenant_created on ta_job (tenant_id, created_at);
create index if not exists idx_ta_notif_read_at on ta_notification_read (read_at);
create index if not exists idx_ta_office_tenant_id on ta_office_info (tenant_id);
create index if not exists idx_ta_office_selected on ta_office_info (selected);
create index if not exists idx_ta_office_archived on ta_office_info (archived);
create index if not exists idx_ta_metric_daily_tenant_date on ta_tenant_metric_daily (tenant_id, snapshot_date);
create index if not exists idx_ta_metric_daily_date on ta_tenant_metric_daily (snapshot_date);
create index if not exists idx_ta_user_snapshot_tenant_name on ta_user_snapshot (tenant_id, display_name);
