CREATE TABLE public.blocked_users (
    id uuid NOT NULL,
    blocked_id uuid NOT NULL,
    blocker_id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL
);

CREATE TABLE public.call_messages (
    id uuid NOT NULL,
    attachment_name character varying(255),
    attachment_type character varying(255),
    attachment_url character varying(255),
    call_id uuid NOT NULL,
    content character varying(4000) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    sender_id uuid NOT NULL
);

CREATE TABLE public.call_participants (
    id uuid NOT NULL,
    call_id uuid NOT NULL,
    display_name character varying(64),
    group_tag character varying(255),
    guest_grant character varying(36),
    joined_at timestamp(6) with time zone NOT NULL,
    kicked boolean,
    left_at timestamp(6) with time zone,
    user_id uuid NOT NULL
);

CREATE TABLE public.calls (
    id uuid NOT NULL,
    chat_id uuid,
    community_channel_id uuid,
    ended_at timestamp(6) with time zone,
    join_code character varying(255),
    media_room_id character varying(255),
    owner_id uuid NOT NULL,
    password_hash character varying(255),
    started_at timestamp(6) with time zone NOT NULL,
    status character varying(255) NOT NULL,
    CONSTRAINT calls_status_check CHECK (((status)::text = ANY ((ARRAY['RINGING'::character varying, 'ACTIVE'::character varying, 'ENDED'::character varying])::text[])))
);

CREATE TABLE public.chat_invites (
    id uuid NOT NULL,
    chat_id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    created_by uuid NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    token character varying(64) NOT NULL,
    used_at timestamp(6) with time zone,
    used_by uuid
);

CREATE TABLE public.chat_members (
    id uuid NOT NULL,
    background_url character varying(255),
    chat_id uuid NOT NULL,
    hidden_at timestamp(6) with time zone,
    last_message_at timestamp(6) with time zone,
    last_message_id uuid,
    left_at timestamp(6) with time zone,
    notifications_muted boolean,
    pinned_at timestamp(6) with time zone,
    role character varying(255),
    user_id uuid NOT NULL
);

CREATE TABLE public.chats (
    id uuid NOT NULL,
    avatar_url character varying(512),
    cover_url character varying(512),
    created_at timestamp(6) with time zone NOT NULL,
    last_message_at timestamp(6) with time zone,
    last_message_id uuid,
    saved_owner_id uuid,
    title character varying(100),
    type character varying(255) NOT NULL,
    CONSTRAINT chats_type_check CHECK (((type)::text = ANY ((ARRAY['PRIVATE'::character varying, 'GROUP'::character varying])::text[])))
);

CREATE TABLE public.communities (
    id uuid NOT NULL,
    avatar_url character varying(255),
    created_at timestamp(6) with time zone NOT NULL,
    name character varying(100) NOT NULL,
    owner_id uuid NOT NULL,
    public_access boolean NOT NULL
);

CREATE TABLE public.community_channel_states (
    id uuid NOT NULL,
    channel_id uuid NOT NULL,
    last_read_at timestamp(6) with time zone,
    muted boolean NOT NULL,
    user_id uuid NOT NULL
);

CREATE TABLE public.community_channels (
    id uuid NOT NULL,
    community_id uuid NOT NULL,
    cover_url character varying(512),
    created_at timestamp(6) with time zone NOT NULL,
    name character varying(100) NOT NULL,
    platform_blocked boolean,
    type character varying(16) NOT NULL
);

CREATE TABLE public.community_members (
    id uuid NOT NULL,
    community_id uuid NOT NULL,
    notifications_muted boolean,
    role character varying(24) NOT NULL,
    user_id uuid NOT NULL
);

CREATE TABLE public.community_messages (
    id uuid NOT NULL,
    attachment_name character varying(255),
    attachment_type character varying(255),
    attachment_url character varying(255),
    channel_id uuid NOT NULL,
    content character varying(4000) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    sender_id uuid NOT NULL
);

CREATE TABLE public.hidden_messages (
    id uuid NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    message_id uuid NOT NULL,
    user_id uuid NOT NULL
);

CREATE TABLE public.hourly_activity (
    id uuid NOT NULL,
    hour_start timestamp(6) with time zone NOT NULL,
    user_id uuid NOT NULL
);

CREATE TABLE public.login_attempts (
    identifier character varying(255) NOT NULL,
    failures integer NOT NULL,
    locked_until timestamp(6) with time zone
);

CREATE TABLE public.messages (
    id uuid NOT NULL,
    attachment_type character varying(16),
    attachment_url character varying(512),
    call_answered boolean,
    call_duration_sec integer,
    chat_id uuid NOT NULL,
    content bytea NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    edited_at timestamp(6) with time zone,
    forward_author text,
    forward_author_id uuid,
    is_deleted boolean,
    quote_text text,
    reply_to_id uuid,
    sender_id uuid NOT NULL,
    status character varying(255),
    system_kind character varying(32),
    system_target_id uuid
);

CREATE TABLE public.pending_registrations (
    id uuid NOT NULL,
    attempts integer NOT NULL,
    code_hash character varying(255) NOT NULL,
    email character varying(255) NOT NULL,
    expires_at timestamp(6) without time zone NOT NULL,
    last_sent_at timestamp(6) without time zone NOT NULL,
    password_hash character varying(255) NOT NULL,
    username character varying(255) NOT NULL
);

CREATE TABLE public.pending_uploads (
    url character varying(255) NOT NULL,
    chat_id uuid NOT NULL,
    type character varying(255) NOT NULL,
    user_id uuid NOT NULL
);

CREATE TABLE public.private_identities (
    user_id uuid NOT NULL,
    backup character varying(256) NOT NULL,
    public_key character varying(88) NOT NULL
);

CREATE TABLE public.refresh_token (
    id uuid NOT NULL,
    expiry_date date,
    refreshed_at timestamp(6) with time zone,
    token character varying(255) NOT NULL,
    valid_until timestamp(6) with time zone,
    user_id uuid NOT NULL
);

CREATE TABLE public.roles (
    id uuid NOT NULL,
    name character varying(50) NOT NULL
);

CREATE TABLE public.two_factor (
    user_id uuid NOT NULL,
    challenge_expires timestamp(6) with time zone,
    challenge_hash character varying(255),
    challenge_purpose character varying(255),
    encrypted_seed character varying(255) NOT NULL,
    last_step bigint NOT NULL,
    recovery_hashes character varying(1000),
    setup_expires timestamp(6) with time zone
);

CREATE TABLE public.users (
    id uuid NOT NULL,
    avatar_url character varying(255),
    bio character varying(200),
    created_at timestamp(6) without time zone,
    default_background_url character varying(255),
    email character varying(40) NOT NULL,
    group_invite_policy character varying(16),
    hide_forward_profile boolean,
    identity_public_key character varying(128),
    last_seen timestamp(6) without time zone,
    password_hash character varying(100) NOT NULL,
    platform_blocked boolean,
    platform_role character varying(255) NOT NULL,
    sessions_revoked_at timestamp(6) with time zone,
    status_text character varying(100),
    tag character varying(50),
    username character varying(50) NOT NULL,
    role_id uuid NOT NULL,
    CONSTRAINT users_platform_role_check CHECK (((platform_role)::text = ANY ((ARRAY['USER'::character varying, 'ADMIN'::character varying])::text[])))
);

ALTER TABLE ONLY public.blocked_users
    ADD CONSTRAINT blocked_users_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.call_messages
    ADD CONSTRAINT call_messages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.call_participants
    ADD CONSTRAINT call_participants_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.calls
    ADD CONSTRAINT calls_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.chat_invites
    ADD CONSTRAINT chat_invites_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.chat_members
    ADD CONSTRAINT chat_members_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.chats
    ADD CONSTRAINT chats_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.communities
    ADD CONSTRAINT communities_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.community_channel_states
    ADD CONSTRAINT community_channel_states_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.community_channels
    ADD CONSTRAINT community_channels_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.community_members
    ADD CONSTRAINT community_members_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.community_messages
    ADD CONSTRAINT community_messages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.hidden_messages
    ADD CONSTRAINT hidden_messages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.hourly_activity
    ADD CONSTRAINT hourly_activity_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.login_attempts
    ADD CONSTRAINT login_attempts_pkey PRIMARY KEY (identifier);

ALTER TABLE ONLY public.messages
    ADD CONSTRAINT messages_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pending_registrations
    ADD CONSTRAINT pending_registrations_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.pending_uploads
    ADD CONSTRAINT pending_uploads_pkey PRIMARY KEY (url);

ALTER TABLE ONLY public.private_identities
    ADD CONSTRAINT private_identities_pkey PRIMARY KEY (user_id);

ALTER TABLE ONLY public.refresh_token
    ADD CONSTRAINT refresh_token_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.two_factor
    ADD CONSTRAINT two_factor_pkey PRIMARY KEY (user_id);

ALTER TABLE ONLY public.calls
    ADD CONSTRAINT uk5rxseeime06e34ixsbos4npvh UNIQUE (join_code);

ALTER TABLE ONLY public.users
    ADD CONSTRAINT uk6dotkott2kjsp8vw4d0m25fb7 UNIQUE (email);

ALTER TABLE ONLY public.hidden_messages
    ADD CONSTRAINT uk6mdopktit6wj3le92i3dnhjr UNIQUE (message_id, user_id);

ALTER TABLE ONLY public.pending_registrations
    ADD CONSTRAINT uk7ff8wqb85sc2cy9rkxmebhrfv UNIQUE (email);

ALTER TABLE ONLY public.community_channel_states
    ADD CONSTRAINT ukcnjc9c6mstlogk4gxvgg15sv6 UNIQUE (channel_id, user_id);

ALTER TABLE ONLY public.hourly_activity
    ADD CONSTRAINT ukek4b8yveqgyaye0yw6ek4pgk6 UNIQUE (user_id, hour_start);

ALTER TABLE ONLY public.community_members
    ADD CONSTRAINT ukfr78n3lo0omh8or6dipyem6ii UNIQUE (community_id, user_id);

ALTER TABLE ONLY public.chats
    ADD CONSTRAINT uknwha4q4fdsj11shy85jyxnh7c UNIQUE (saved_owner_id);

ALTER TABLE ONLY public.chat_invites
    ADD CONSTRAINT uknx1j0pay1d57g0k5tqd26u2o7 UNIQUE (token);

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT ukofx66keruapi6vyqpv6f2or37 UNIQUE (name);

ALTER TABLE ONLY public.refresh_token
    ADD CONSTRAINT ukr4k4edos30bx9neoq81mdvwph UNIQUE (token);

ALTER TABLE ONLY public.blocked_users
    ADD CONSTRAINT uksjs9rx68tjx90xii3mctenqul UNIQUE (blocker_id, blocked_id);

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

CREATE INDEX idx_call_messages_file ON public.call_messages USING btree (attachment_url);

CREATE INDEX idx_community_messages_file ON public.community_messages USING btree (attachment_url);

CREATE INDEX idx_messages_file ON public.messages USING btree (attachment_url);

ALTER TABLE ONLY public.refresh_token
    ADD CONSTRAINT fkjtx87i0jvq2svedphegvdwcuy FOREIGN KEY (user_id) REFERENCES public.users(id);

ALTER TABLE ONLY public.users
    ADD CONSTRAINT fkp56c1712k691lhsyewcssf40f FOREIGN KEY (role_id) REFERENCES public.roles(id);
