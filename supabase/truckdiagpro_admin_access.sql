-- TruckDiagPRO: grant administrator access to one Supabase Auth user.
-- This does NOT expose the password or any secret key.

create table if not exists public.truckdiag_admins (
    user_id uuid primary key references auth.users(id) on delete cascade,
    email text not null unique,
    created_at timestamptz not null default now()
);

alter table public.truckdiag_admins enable row level security;

grant usage on schema public to authenticated;
grant select on public.truckdiag_admins to authenticated;

drop policy if exists "Admins can read their own admin record" on public.truckdiag_admins;
create policy "Admins can read their own admin record"
on public.truckdiag_admins
for select
to authenticated
using (user_id = auth.uid());

insert into public.truckdiag_admins (user_id, email)
values ('26e73d44-63fa-488e-ad71-e19507147158', 'zverkovaalina201@gmail.com')
on conflict (user_id) do update set email = excluded.email;

create or replace function public.is_truckdiag_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.truckdiag_admins
        where user_id = auth.uid()
    );
$$;

revoke all on function public.is_truckdiag_admin() from public;
grant execute on function public.is_truckdiag_admin() to authenticated;

grant insert, update, delete on public.catalog_files to authenticated;

drop policy if exists "TruckDiag admins can insert catalog files" on public.catalog_files;
create policy "TruckDiag admins can insert catalog files"
on public.catalog_files for insert to authenticated
with check (public.is_truckdiag_admin());

drop policy if exists "TruckDiag admins can update catalog files" on public.catalog_files;
create policy "TruckDiag admins can update catalog files"
on public.catalog_files for update to authenticated
using (public.is_truckdiag_admin())
with check (public.is_truckdiag_admin());

drop policy if exists "TruckDiag admins can delete catalog files" on public.catalog_files;
create policy "TruckDiag admins can delete catalog files"
on public.catalog_files for delete to authenticated
using (public.is_truckdiag_admin());

drop policy if exists "TruckDiag admins can upload materials" on storage.objects;
create policy "TruckDiag admins can upload materials"
on storage.objects for insert to authenticated
with check (bucket_id = 'truckdiag-materials' and public.is_truckdiag_admin());

drop policy if exists "TruckDiag admins can update materials" on storage.objects;
create policy "TruckDiag admins can update materials"
on storage.objects for update to authenticated
using (bucket_id = 'truckdiag-materials' and public.is_truckdiag_admin())
with check (bucket_id = 'truckdiag-materials' and public.is_truckdiag_admin());

drop policy if exists "TruckDiag admins can delete materials" on storage.objects;
create policy "TruckDiag admins can delete materials"
on storage.objects for delete to authenticated
using (bucket_id = 'truckdiag-materials' and public.is_truckdiag_admin());
