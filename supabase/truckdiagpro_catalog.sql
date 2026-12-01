-- Run in Supabase Dashboard -> SQL Editor.
-- Public read only. Upload documents through Supabase Dashboard initially.
-- Never put a service_role/secret key in the Android app.
create table if not exists public.catalog_files (
 id uuid primary key default gen_random_uuid(),
 name text not null,
 brand text not null default '',
 model text not null default '',
 year text not null default '',
 system text not null default '',
 description text not null default '',
 storage_path text not null unique,
 created_at timestamptz not null default now()
);
alter table public.catalog_files enable row level security;
grant usage on schema public to anon, authenticated;
grant select on public.catalog_files to anon, authenticated;
drop policy if exists "Catalog is readable by everyone" on public.catalog_files;
create policy "Catalog is readable by everyone" on public.catalog_files for select to anon, authenticated using (true);
insert into storage.buckets(id,name,public) values('truckdiag-materials','truckdiag-materials',true)
on conflict(id) do update set public=true;
drop policy if exists "Public can read TruckDiagPRO materials" on storage.objects;
create policy "Public can read TruckDiagPRO materials" on storage.objects for select to anon,authenticated using(bucket_id='truckdiag-materials');
-- No public write/delete policies: app users cannot upload or delete documents.
