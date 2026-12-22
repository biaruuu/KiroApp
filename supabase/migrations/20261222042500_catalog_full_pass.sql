-- How many complete walks over every anime the sync job has finished.
alter table public.catalog_meta add column passes integer not null default 0;
