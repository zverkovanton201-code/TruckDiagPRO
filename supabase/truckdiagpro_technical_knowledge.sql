-- TruckDiagPRO: source-backed technical knowledge base for the AI assistant.
-- Apply this file in Supabase SQL Editor before expecting document retrieval to return results.

create table if not exists public.technical_knowledge_entries (
    id uuid primary key default gen_random_uuid(),
    brand text not null,
    model text not null default '',
    year_from integer,
    year_to integer,
    engine text not null default '',
    system text not null default '',
    component text not null default '',
    diagnostic_code text not null default '',
    title text not null,
    content text not null,
    source_title text not null,
    source_publisher text not null default '',
    source_url text not null default '',
    source_page text not null default '',
    document_revision text not null default '',
    verification_status text not null default 'draft'
        check (verification_status in ('draft','reviewed','verified','rejected')),
    verified_by text not null default '',
    verified_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    search_vector tsvector generated always as (
        setweight(to_tsvector('simple', coalesce(brand,'')), 'A') ||
        setweight(to_tsvector('simple', coalesce(model,'')), 'A') ||
        setweight(to_tsvector('simple', coalesce(engine,'')), 'B') ||
        setweight(to_tsvector('simple', coalesce(system,'')), 'A') ||
        setweight(to_tsvector('simple', coalesce(component,'')), 'A') ||
        setweight(to_tsvector('simple', coalesce(diagnostic_code,'')), 'A') ||
        setweight(to_tsvector('simple', coalesce(title,'')), 'A') ||
        setweight(to_tsvector('simple', coalesce(content,'')), 'B')
    ) stored
);

create index if not exists technical_knowledge_search_idx
    on public.technical_knowledge_entries using gin(search_vector);
create index if not exists technical_knowledge_vehicle_idx
    on public.technical_knowledge_entries(brand, model, year_from, year_to);
create index if not exists technical_knowledge_code_idx
    on public.technical_knowledge_entries(brand, diagnostic_code);

alter table public.technical_knowledge_entries enable row level security;
grant select on public.technical_knowledge_entries to anon, authenticated;
grant insert, update, delete on public.technical_knowledge_entries to authenticated;

drop policy if exists "Public can read verified technical knowledge" on public.technical_knowledge_entries;
create policy "Public can read verified technical knowledge"
on public.technical_knowledge_entries for select to anon, authenticated
using (verification_status = 'verified');

drop policy if exists "Admins can insert technical knowledge" on public.technical_knowledge_entries;
create policy "Admins can insert technical knowledge"
on public.technical_knowledge_entries for insert to authenticated
with check (public.is_truckdiag_admin());

drop policy if exists "Admins can update technical knowledge" on public.technical_knowledge_entries;
create policy "Admins can update technical knowledge"
on public.technical_knowledge_entries for update to authenticated
using (public.is_truckdiag_admin()) with check (public.is_truckdiag_admin());

drop policy if exists "Admins can delete technical knowledge" on public.technical_knowledge_entries;
create policy "Admins can delete technical knowledge"
on public.technical_knowledge_entries for delete to authenticated
using (public.is_truckdiag_admin());

create or replace function public.search_technical_knowledge(
    p_query text,
    p_brand text default null,
    p_model text default null,
    p_year integer default null,
    p_limit integer default 6
)
returns table (
    id uuid,
    brand text,
    model text,
    year_from integer,
    year_to integer,
    engine text,
    system text,
    component text,
    diagnostic_code text,
    title text,
    content text,
    source_title text,
    source_publisher text,
    source_url text,
    source_page text,
    document_revision text,
    relevance real
)
language sql
stable
security invoker
set search_path = public
as $$
    with q as (
        select websearch_to_tsquery('simple', coalesce(nullif(trim(p_query),''), 'technical')) as tsq
    )
    select
        k.id, k.brand, k.model, k.year_from, k.year_to, k.engine,
        k.system, k.component, k.diagnostic_code, k.title, k.content,
        k.source_title, k.source_publisher, k.source_url, k.source_page,
        k.document_revision,
        ts_rank(k.search_vector, q.tsq) as relevance
    from public.technical_knowledge_entries k
    cross join q
    where k.verification_status = 'verified'
      and (p_brand is null or p_brand = '' or k.brand ilike '%' || p_brand || '%')
      and (p_model is null or p_model = '' or k.model = '' or k.model ilike '%' || p_model || '%')
      and (p_year is null or
           ((k.year_from is null or p_year >= k.year_from) and
            (k.year_to is null or p_year <= k.year_to)))
      and (
          k.search_vector @@ q.tsq
          or exists (
              select 1
              from regexp_split_to_table(coalesce(p_query,''), '\\s+') as term
              where length(regexp_replace(term, '[^[:alnum:]_]+', '', 'g')) >= 3
                and k.search_vector @@ plainto_tsquery(
                    'simple',
                    regexp_replace(term, '[^[:alnum:]_]+', '', 'g')
                )
          )
          or (length(trim(coalesce(p_query,''))) >= 3 and
              (k.title ilike '%' || trim(p_query) || '%' or
               k.component ilike '%' || trim(p_query) || '%' or
               k.diagnostic_code ilike '%' || trim(p_query) || '%'))
      )
    order by relevance desc, k.updated_at desc
    limit greatest(1, least(coalesce(p_limit,6),10));
$$;

grant execute on function public.search_technical_knowledge(text,text,text,integer,integer) to anon, authenticated;
