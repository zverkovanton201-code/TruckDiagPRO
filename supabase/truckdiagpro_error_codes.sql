-- TruckDiagPRO shared online diagnostic error-code database.
create table if not exists public.error_code_entries (
    id uuid primary key default gen_random_uuid(),
    brand text not null,
    model text not null default '',
    code text not null,
    title text not null,
    description text not null default '',
    causes jsonb not null default '[]'::jsonb,
    checks jsonb not null default '[]'::jsonb,
    repair jsonb not null default '[]'::jsonb,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint error_code_entries_brand_model_code_key unique (brand, model, code)
);
alter table public.error_code_entries enable row level security;
grant select on public.error_code_entries to anon, authenticated;
grant insert, update, delete on public.error_code_entries to authenticated;
drop policy if exists "Anyone can read diagnostic error codes" on public.error_code_entries;
create policy "Anyone can read diagnostic error codes"
on public.error_code_entries for select to anon, authenticated using (true);
drop policy if exists "TruckDiag admins can insert error codes" on public.error_code_entries;
create policy "TruckDiag admins can insert error codes"
on public.error_code_entries for insert to authenticated
with check (public.is_truckdiag_admin());
drop policy if exists "TruckDiag admins can update error codes" on public.error_code_entries;
create policy "TruckDiag admins can update error codes"
on public.error_code_entries for update to authenticated
using (public.is_truckdiag_admin()) with check (public.is_truckdiag_admin());
drop policy if exists "TruckDiag admins can delete error codes" on public.error_code_entries;
create policy "TruckDiag admins can delete error codes"
on public.error_code_entries for delete to authenticated
using (public.is_truckdiag_admin());
