const LANG_KEY = 'opentransit_lang';
function detectInitialLang() {
    try {
        const saved = localStorage.getItem(LANG_KEY);
        if (saved === 'cs' || saved === 'en') return saved;
    } catch { /* ignore */ }
    const nav = (navigator.language || '').toLowerCase();
    return (nav.startsWith('cs') || nav.startsWith('sk')) ? 'cs' : 'en';
}
let currentLang = detectInitialLang();

const TRANSLATIONS = {
    cs: {
        select_country: 'Vybrat zemi',
        country_cz: 'Česko',
        country_sk: 'Slovensko',
        country_nl: 'Nizozemsko',
        country_ch: 'Švýcarsko',
        country_lu: 'Lucembursko',
        country_dk: 'Dánsko',
        country_ee: 'Estonsko',
        country_ie: 'Irsko',
        tab_connections: 'Spojení',
        tab_planner: 'Plánovač cesty',
        switch_lang_title: 'Switch to English',
        switch_lang_aria: 'Přepnout jazyk',
        download_apk_title: 'Stáhnout Android aplikaci (APK)',
        download_app: 'Stáhnout aplikaci',
        timetable_status_title: 'Stav jízdních řádů',
        loading_data: 'Načítám data…',
        data_status: 'Data od {date} • {count} úseků',
        offline: 'Offline',
        from: 'Odkud',
        to: 'Kam',
        swap_stops: 'Prohodit zastávky',
        placeholder_cz_from: 'Např. Miletín, náměstí',
        placeholder_cz_to: 'Např. Hořice, autobusová stanice',
        placeholder_sk_from: 'Např. Bratislava hl.st.',
        placeholder_sk_to: 'Např. Košice',
        placeholder_nl_from: 'Např. Amsterdam Centraal',
        placeholder_nl_to: 'Např. Rotterdam Centraal',
        placeholder_ch_from: 'Např. Zürich HB',
        placeholder_ch_to: 'Např. Bern',
        placeholder_lu_from: 'Např. Luxembourg, Gare Centrale',
        placeholder_lu_to: 'Např. Esch-sur-Alzette',
        placeholder_dk_from: 'Např. København H',
        placeholder_dk_to: 'Např. Aarhus H',
        placeholder_ee_from: 'Např. Balti jaam',
        placeholder_ee_to: 'Např. Tartu',
        placeholder_ie_from: 'Např. Dublin Heuston',
        placeholder_ie_to: 'Např. Cork',
        via_placeholder: 'Přes zastávku (nepovinné, např. Hradec Králové)',
        via_prefix: 'Přes: {name}',
        remove: 'Odebrat',
        time_label: 'Čas',
        departure: 'Odjezd',
        arrive_by: 'Příjezd do',
        date_time: 'Datum a čas',
        now: 'Nyní',
        passenger_age: 'Věk cestujícího',
        age_adult: 'Dospělý (26–64 let)',
        age_child6: 'Dítě (0–5 let)',
        age_child12: 'Dítě (6–12 let)',
        age_youth: 'Mládež (13–17 let)',
        age_student: 'Student (18–25 let)',
        age_senior: 'Senior (65+ let)',
        cd_adult: 'Flexi základní',
        cd_child6: 'Dítě do 6 let (zdarma)',
        cd_child12: 'Dítě 6–15 let (50 %)',
        cd_youth: 'Žák / Mládež (50 %)',
        cd_student: 'Student ISIC (50 %)',
        cd_senior: 'Senior 65+ (50 %)',
        filters: 'Filtry',
        search: 'Vyhledat',
        connections_count: 'Počet spojů',
        count_1: '1 spoj',
        count_3: '3 spoje',
        count_5: '5 spojů',
        max_walk: 'Max. chůze',
        transport_modes: 'Dopravní prostředky',
        mode_train: 'Vlak',
        mode_bus: 'Bus',
        mode_tram: 'Tramvaj',
        mode_metro: 'Metro',
        max_transfers: 'Max. přestupů',
        transfers_any: 'Bez omezení',
        transfers_direct: 'Jen přímé',
        transfers_1: 'Max. 1 přestup',
        transfers_2: 'Max. 2 přestupy',
        transfers_3: 'Max. 3 přestupy',
        walk_speed: 'Rychlost chůze',
        walk_slow: 'Pomalá',
        walk_normal: 'Normální',
        walk_fast: 'Rychlá',
        include_bikes: 'Sdílená kola',
        include_running: 'Doběhnutím',
        reset_filters: 'Obnovit filtry',
        min_transfer: 'Min. přestup',
        wheelchair_only_title: 'Pouze bezbariérové spoje',
        wheelchair: 'Bezbariérové',
        quick_home_title: 'Rychlá trasa domů',
        quick_work_title: 'Rychlá trasa do práce / školy',
        set_home: 'Nastavit Domů',
        set_work: 'Nastavit Práce / škola',
        home_with_name: 'Domů ({name})',
        work_with_name: 'Práce ({name})',
        quick_place_alert: 'Nejdřív vyber zastávku v poli Odkud nebo Kam a pak klikni na "{label}".',
        pin_route_title: 'Připnout aktuální trasu mezi oblíbené',
        favorites: 'Oblíbené',
        pinned_route: 'V oblíbených',
        pin_route: 'Připnout trasu',
        favorites_colon: 'Oblíbené:',
        recent_colon: 'Nedávné:',
        earlier_connections: 'Dřívější spoje',
        later_connections: 'Pozdější spoje',
        route_map: 'Mapa trasy',
        map_metro_title: 'Zobrazit linky pražského metra A, B, C',
        map_pid_title: 'Zobrazit tarifní pásma PID',
        map_idsjmk_title: 'Zobrazit tarifní zóny IDS JMK',
        map_idol_title: 'Zobrazit tarifní zóny IDOL',
        map_iredo_title: 'Zobrazit tarifní zóny IREDO',
        zones_pid: 'Zóny PID',
        zones_idsjmk: 'Zóny IDS JMK',
        zones_idol: 'Zóny IDOL',
        zones_iredo: 'Zóny IREDO',
        close_map: 'Zavřít mapu',
        legend_route: 'Trasa spoje',
        legend_walk: 'Přesun pěšky',
        fares_and_tariffs: 'Jízdné a tarify',
        close_fares: 'Zavřít ceník',
        close_trip_info: 'Zavřít informace o spoji',
        city_label: 'obec',
        city_stops_chip: 'obec • {count} zast.',
        err_invalid_stops: 'Vyber prosím platnou výchozí a cílovou zastávku.',
        err_search_failed: 'Nepodařilo se vyhledat spojení.',
        err_server: 'Chyba při komunikaci se serverem.',
        err_no_connections: 'Pro trasu {origin} → {target} nebylo nalezeno žádné spojení.',
        platform_title: 'Nástupiště',
        fare_zone_title: 'Tarifní zóna',
        trip_generic: 'Spoj',
        trolleybus_prefix: 'Trolejbus ',
        train_generic: 'Vlak',
        delay_at_stop: ' • u zastávky {stop}',
        delay_current: 'Aktuální zpoždění',
        delay_early: 'Náskok',
        delay_ontime_title: 'Jede včas',
        ontime: 'Včas',
        warn_miss_transfer: 'Pozor: zpoždění (+{min} min) pravděpodobně nestihne přestup!',
        warn_tight_transfer: 'Těsný přestup kvůli zpoždění (+{min} min) — zbývá jen {buf} min.',
        bikes_available: '{count} volných',
        bikes_zero: 'momentálně 0 volných',
        bikes_may_not_be_avail: 'Nemusí být vždy volné',
        bike_leg_text: 'Sdílené kolo / koloběžka asi {min} min{km} ({from} → {to})',
        transfer_same_run: 'Rychlý přestup v rámci zastávky ({min} min)',
        transfer_same_walk: 'Přestup v rámci zastávky ({min} min)',
        transfer_run: 'Během asi {min} min ({from} → {to})',
        transfer_walk: 'Přesun pěšky asi {min} min ({from} → {to})',
        towards: 'směr {headsign}',
        trip_info_title: 'Informace o spoji',
        disruption_count: 'Výluka ({count})',
        stops_btn: 'Zastávky',
        run_pill_title: 'Při normálním běhu (~9 km/h) stihneš tento dřívější spoj',
        run_pill_label: 'Během to stihneš',
        bike_pill_title: 'Vyžaduje sdílené kolo nebo koloběžku — nemusí být vždy volné',
        bike_pill_label: 'Kolo / koloběžka (nemusí být volné)',
        next_possible_conn: 'Další možný spoj z {stop}:',
        direct: 'Přímý spoj',
        transfer_1: '1 přestup',
        transfers_few: '{n} přestupy',
        transfers_many: '{n} přestupů',
        map_btn: 'Mapa',
        show_fares: 'Zobrazit ceny',
        child_free: 'Dítě do 6 let (zdarma)',
        discount_50: 'Zlevněná 50 % ({age})',
        free_with_age: '{age} (zdarma)',
        reduced_50: 'Zvýhodněná 50 % ({age})',
        card_app_iredo: '(BČK / app)',
        cash: '(hotově)',
        tariff_label: 'Tarif:',
        validity_label: 'Platnost:',
        tariff_units: '({units} jednic)',
        prague_zone: 'Praha (P)',
        pid_zones_list: 'Pásma {zones}',
        paper_ticket: '(papírová)',
        jmk_zones_list: 'Zóny {zones}',
        loading_idol_ticket: 'Načítám jízdenku IDOL ({from} → {to})…',
        class_label: 'Třída:',
        class_2: '2. třída',
        class_1: '1. třída',
        price_from: 'od {from}',
        price_to: '(do {to})',
        connection_label: 'Spoj:',
        loading_rj_ticket: 'Načítám jízdenku RegioJet ({from} → {to})…',
        trip_total: 'Celkem za cestu',
        card_app_total: '(karta / app)',
        cash_paper_total: '(hotově / papírová)',
        iredo_split_info: 'Rozděleno na {count} jízdenky IREDO (bod rozdělení: <strong>{stop}</strong>)',
        tariff_split_info: 'Přestupní bod IREDO ↔ PID: <strong>{stop}</strong>',
        fares_modal_title: 'Jízdné: {origin} → {target}',
        loading_fare: 'Načítám cenu ({hint})…',
        flag_request_stop: 'Zastávka na znamení',
        flag_on_demand: 'Zastávka na zavolání / objednání předem',
        flag_boarding_only: 'Pouze pro nástup',
        flag_alighting_only: 'Pouze pro výstup',
        map_popup_bike_est: 'Sdílené kolo / koloběžka • cca {min} min (nemusí být vždy volné)',
        map_popup_walk_est: 'Pěší přesun • cca {min} min',
        map_popup_bike_exact: 'Sdílené kolo / koloběžka • {km} km (cca {min} min) • nemusí být vždy volné',
        map_popup_walk_exact: 'Pěší přesun • {m} m (cca {min} min)',
        map_live_status: 'Stav: {status}',
        map_live_last: 'Naposledy: {stop}',
        map_pid_zone: 'PID pásmo {zone}',
        map_idsjmk_zone: 'IDS JMK zóna {zone}',
        map_idol_zone: 'IDOL zóna {zone}',
        attr_wheelchair: 'Bezbariérový spoj (vhodné pro vozíčkáře a kočárky)',
        attr_night: 'Noční spoj',
        attr_regional: 'Regionální linka',
        attr_replacement: 'Náhradní doprava (výlukový spoj)',
        attr_limited: 'Spoj s omezeným nebo mimořádným provozem',
        attr_request_stops: 'Na trase jsou zastávky na znamení',
        attr_booking_required: 'Některé zastávky vyžadují objednání předem',
        attr_boarding_only: 'Některé zastávky jsou pouze pro nástup',
        attr_alighting_only: 'Některé zastávky jsou pouze pro výstup',
        attr_guaranteed_conn: 'Na trase je zajištěný / čekající přípoj',
        attr_through_carriage: 'Přímý vůz — pokračuje bez nutnosti přestupu',
        disruptions_section: 'Mimořádnosti a výluky',
        disruption_detail: 'Detail výluky ({source}) ↗',
        train_amenities_section: 'Služby ve vlaku (ČD)',
        loading_train_amenities: 'Načítám služby ve vlaku…',
        operator_label: 'Dopravce: {name}',
        no_special_notes: 'Žádné zvláštní poznámky k tomuto spoji',
        service_info_title: 'Informace o spoji',
        comp_title: 'Řazení vlaku',
        comp_estimated: 'Orientační řazení',
        comp_car_label: 'Vůz {num}',
        comp_sector: 'Sektor {sector}',
        comp_seats_count: '{count} míst',
        comp_loco: 'Lokomotiva {label}',
        comp_direction_travel: 'Směr jízdy',
        comp_zone_quiet: 'Tichý oddíl',
        comp_zone_kids: 'Dětský oddíl',
        comp_zone_screen: 'Obrazovky v sedadlech',
        comp_zone_first: '1. třída 2+1',
        comp_seat_hint: 'Klikněte na libovolné sedadlo pro detail umístění a orientace',
        comp_seat_selected: 'Sedadlo {num}',
        comp_pos_window: 'U okna',
        comp_pos_aisle: 'U uličky',
        comp_pos_middle: 'Prostřední',
        comp_pos_solo: 'Samostatné (okno i ulička)',
        comp_facing_fwd: 'Po směru jízdy',
        comp_facing_bwd: 'Proti směru jízdy',
        comp_facing_side: 'Bokem do uličky',
        comp_feat_table: 'Se stolkem',
        comp_feat_compartment: 'Kupé',
        comp_feat_bistro: 'Jídelní stůl',
        comp_feat_power: 'Zásuvka 230 V',
        comp_feat_wifi: 'Wi-Fi',
        comp_feat_screen: 'Obrazovka',
        comp_feat_quiet: 'Tichá zóna',
        comp_feat_kids: 'Dětský oddíl',
        comp_am_tally_1: '1. třída',
        comp_am_tally_2: '2. třída',
        comp_am_armchair: 'Komfortní sedadla',
        comp_am_pedal_bike: 'Přeprava kol',
        comp_am_wc: 'WC',
        comp_am_accessible: 'Bezbariérový přístup',
        comp_am_child_care: 'Dětský oddíl',
        comp_am_volume_off: 'Tichý oddíl',
        comp_am_restaurant: 'Bistro / občerstvení',
        comp_am_utensils: 'Bistro / občerstvení',
        comp_am_wifi: 'Wi-Fi',
        comp_am_power: 'Zásuvky 230 V',
        copy_connection_code: 'Kopírovat kód spoje',
        copied: 'Zkopírováno!',
        cl_title: 'Plánek vozidla',
        cl_front: 'Směr jízdy',
        cl_seat_standard: 'Standardní sedadlo',
        cl_seat_priority: 'Prioritní sedadlo',
        cl_seat_fold: 'Sklopné sedadlo',
        cl_facing_right: 'Bokem vpravo',
        cl_facing_left: 'Bokem vlevo',
        cl_seat_generic: 'Sedadlo'
    },
    en: {
        select_country: 'Select country',
        country_cz: 'Czechia',
        country_sk: 'Slovakia',
        country_nl: 'Netherlands',
        country_ch: 'Switzerland',
        country_lu: 'Luxembourg',
        country_dk: 'Denmark',
        country_ee: 'Estonia',
        country_ie: 'Ireland',
        tab_connections: 'Connections',
        tab_planner: 'Trip planner',
        switch_lang_title: 'Přepnout do češtiny',
        switch_lang_aria: 'Switch language',
        download_apk_title: 'Download Android app (APK)',
        download_app: 'Download app',
        timetable_status_title: 'Timetable status',
        loading_data: 'Loading data…',
        data_status: 'Data from {date} • {count} segments',
        offline: 'Offline',
        from: 'From',
        to: 'To',
        swap_stops: 'Swap stops',
        placeholder_cz_from: 'e.g. Miletín, náměstí',
        placeholder_cz_to: 'e.g. Hořice, autobusová stanice',
        placeholder_sk_from: 'e.g. Bratislava hl.st.',
        placeholder_sk_to: 'e.g. Košice',
        placeholder_nl_from: 'e.g. Amsterdam Centraal',
        placeholder_nl_to: 'e.g. Rotterdam Centraal',
        placeholder_ch_from: 'e.g. Zürich HB',
        placeholder_ch_to: 'e.g. Bern',
        placeholder_lu_from: 'e.g. Luxembourg, Gare Centrale',
        placeholder_lu_to: 'e.g. Esch-sur-Alzette',
        placeholder_dk_from: 'e.g. København H',
        placeholder_dk_to: 'e.g. Aarhus H',
        placeholder_ee_from: 'e.g. Balti jaam',
        placeholder_ee_to: 'e.g. Tartu',
        placeholder_ie_from: 'e.g. Dublin Heuston',
        placeholder_ie_to: 'e.g. Cork',
        via_placeholder: 'Via stop (optional, e.g. Hradec Králové)',
        via_prefix: 'Via: {name}',
        remove: 'Remove',
        time_label: 'Time',
        departure: 'Departure',
        arrive_by: 'Arrive by',
        date_time: 'Date & time',
        now: 'Now',
        passenger_age: 'Passenger age',
        age_adult: 'Adult (26–64)',
        age_child6: 'Child (0–5)',
        age_child12: 'Child (6–12)',
        age_youth: 'Youth (13–17)',
        age_student: 'Student (18–25)',
        age_senior: 'Senior (65+)',
        cd_adult: 'Flexi standard',
        cd_child6: 'Child under 6 (free)',
        cd_child12: 'Child 6–15 (50%)',
        cd_youth: 'Youth (50%)',
        cd_student: 'Student ISIC (50%)',
        cd_senior: 'Senior 65+ (50%)',
        filters: 'Filters',
        search: 'Search',
        connections_count: 'Connections',
        count_1: '1 connection',
        count_3: '3 connections',
        count_5: '5 connections',
        max_walk: 'Max. walk',
        transport_modes: 'Transport modes',
        mode_train: 'Train',
        mode_bus: 'Bus',
        mode_tram: 'Tram',
        mode_metro: 'Metro',
        max_transfers: 'Max transfers',
        transfers_any: 'Any',
        transfers_direct: 'Direct only',
        transfers_1: 'Max 1 transfer',
        transfers_2: 'Max 2 transfers',
        transfers_3: 'Max 3 transfers',
        walk_speed: 'Walk speed',
        walk_slow: 'Slow',
        walk_normal: 'Normal',
        walk_fast: 'Fast',
        include_bikes: 'Shared bikes',
        include_running: 'Catch by running',
        reset_filters: 'Reset filters',
        min_transfer: 'Min. transfer',
        wheelchair_only_title: 'Wheelchair-accessible connections only',
        wheelchair: 'Wheelchair accessible',
        quick_home_title: 'Quick route home',
        quick_work_title: 'Quick route to work / school',
        set_home: 'Set Home',
        set_work: 'Set Work / school',
        home_with_name: 'Home ({name})',
        work_with_name: 'Work ({name})',
        quick_place_alert: 'First select a stop in the From or To field, then click "{label}".',
        pin_route_title: 'Pin current route to favorites',
        favorites: 'Favorites',
        pinned_route: 'Pinned',
        pin_route: 'Pin route',
        favorites_colon: 'Favorites:',
        recent_colon: 'Recent:',
        earlier_connections: 'Earlier connections',
        later_connections: 'Later connections',
        route_map: 'Route map',
        map_metro_title: 'Show Prague metro lines A, B, C',
        map_pid_title: 'Show PID fare zones',
        map_idsjmk_title: 'Show IDS JMK fare zones',
        map_idol_title: 'Show IDOL fare zones',
        map_iredo_title: 'Show IREDO fare zones',
        zones_pid: 'PID zones',
        zones_idsjmk: 'IDS JMK zones',
        zones_idol: 'IDOL zones',
        zones_iredo: 'IREDO zones',
        close_map: 'Close map',
        legend_route: 'Route',
        legend_walk: 'Walk',
        fares_and_tariffs: 'Fares & tickets',
        close_fares: 'Close fares',
        close_trip_info: 'Close connection info',
        city_label: 'city',
        city_stops_chip: 'city • {count} stops',
        err_invalid_stops: 'Please select a valid origin and destination stop.',
        err_search_failed: 'Failed to search for connections.',
        err_server: 'Error communicating with the server.',
        err_no_connections: 'No connections found for {origin} → {target}.',
        platform_title: 'Platform',
        fare_zone_title: 'Fare zone',
        trip_generic: 'Trip',
        trolleybus_prefix: 'Trolleybus ',
        train_generic: 'Train',
        delay_at_stop: ' • near {stop}',
        delay_current: 'Current delay',
        delay_early: 'Ahead of schedule',
        delay_ontime_title: 'On time',
        ontime: 'On time',
        warn_miss_transfer: 'Warning: delay (+{min} min) will likely miss the transfer!',
        warn_tight_transfer: 'Tight transfer due to delay (+{min} min) — only {buf} min left.',
        bikes_available: '{count} available',
        bikes_zero: 'currently 0 available',
        bikes_may_not_be_avail: 'Availability not guaranteed',
        bike_leg_text: 'Shared bike / scooter approx. {min} min{km} ({from} → {to})',
        transfer_same_run: 'Quick transfer within station ({min} min)',
        transfer_same_walk: 'Transfer within station ({min} min)',
        transfer_run: 'Run approx. {min} min ({from} → {to})',
        transfer_walk: 'Walk approx. {min} min ({from} → {to})',
        towards: 'towards {headsign}',
        trip_info_title: 'Connection info',
        disruption_count: 'Disruption ({count})',
        stops_btn: 'Stops',
        run_pill_title: 'Catchable by running (~9 km/h) to make this earlier connection',
        run_pill_label: 'Catchable by running',
        bike_pill_title: 'Requires a shared bike or scooter — availability not guaranteed',
        bike_pill_label: 'Bike / scooter (may not be available)',
        next_possible_conn: 'Next possible connection from {stop}:',
        direct: 'Direct',
        transfer_1: '1 transfer',
        transfers_few: '{n} transfers',
        transfers_many: '{n} transfers',
        map_btn: 'Map',
        show_fares: 'Show fares',
        child_free: 'Child under 6 (free)',
        discount_50: '50% discount ({age})',
        free_with_age: '{age} (free)',
        reduced_50: '50% reduced ({age})',
        card_app_iredo: '(card / app)',
        cash: '(cash)',
        tariff_label: 'Fare:',
        validity_label: 'Validity:',
        tariff_units: '({units} units)',
        prague_zone: 'Prague (P)',
        pid_zones_list: 'Zones {zones}',
        paper_ticket: '(paper)',
        jmk_zones_list: 'Zones {zones}',
        loading_idol_ticket: 'Loading IDOL ticket ({from} → {to})…',
        class_label: 'Class:',
        class_2: '2nd class',
        class_1: '1st class',
        price_from: 'from {from}',
        price_to: '(up to {to})',
        connection_label: 'Connection:',
        loading_rj_ticket: 'Loading RegioJet ticket ({from} → {to})…',
        trip_total: 'Trip total',
        card_app_total: '(card / app)',
        cash_paper_total: '(cash / paper)',
        iredo_split_info: 'Split into {count} IREDO tickets (split point: <strong>{stop}</strong>)',
        tariff_split_info: 'IREDO ↔ PID transfer point: <strong>{stop}</strong>',
        fares_modal_title: 'Fares: {origin} → {target}',
        loading_fare: 'Loading fare ({hint})…',
        flag_request_stop: 'Request stop',
        flag_on_demand: 'On-demand / booking required stop',
        flag_boarding_only: 'Boarding only',
        flag_alighting_only: 'Alighting only',
        map_popup_bike_est: 'Shared bike / scooter • approx. {min} min (availability not guaranteed)',
        map_popup_walk_est: 'Walk • approx. {min} min',
        map_popup_bike_exact: 'Shared bike / scooter • {km} km (approx. {min} min) • availability not guaranteed',
        map_popup_walk_exact: 'Walk • {m} m (approx. {min} min)',
        map_live_status: 'Status: {status}',
        map_live_last: 'Last seen: {stop}',
        map_pid_zone: 'PID zone {zone}',
        map_idsjmk_zone: 'IDS JMK zone {zone}',
        map_idol_zone: 'IDOL zone {zone}',
        attr_wheelchair: 'Wheelchair-accessible connection (suitable for wheelchairs & strollers)',
        attr_night: 'Night service',
        attr_regional: 'Regional line',
        attr_replacement: 'Replacement service (disruption shuttle)',
        attr_limited: 'Limited or special operation service',
        attr_request_stops: 'Route includes request stops',
        attr_booking_required: 'Some stops require advance booking',
        attr_boarding_only: 'Some stops are boarding only',
        attr_alighting_only: 'Some stops are alighting only',
        attr_guaranteed_conn: 'Guaranteed / waiting connection on route',
        attr_through_carriage: 'Through carriage — continues without transfer',
        disruptions_section: 'Disruptions & alerts',
        disruption_detail: 'Disruption details ({source}) ↗',
        train_amenities_section: 'On-board train services (ČD)',
        loading_train_amenities: 'Loading on-board train services…',
        operator_label: 'Operator: {name}',
        no_special_notes: 'No special notes for this connection',
        service_info_title: 'Service info',
        comp_title: 'Train composition',
        comp_estimated: 'Estimated consist',
        comp_car_label: 'Car {num}',
        comp_sector: 'Sector {sector}',
        comp_seats_count: '{count} seats',
        comp_loco: 'Locomotive {label}',
        comp_direction_travel: 'Direction of travel',
        comp_zone_quiet: 'Quiet zone',
        comp_zone_kids: 'Kids zone',
        comp_zone_screen: 'Seatback screens',
        comp_zone_first: '1st class 2+1',
        comp_seat_hint: 'Click any seat to inspect position and orientation',
        comp_seat_selected: 'Seat {num}',
        comp_pos_window: 'Window',
        comp_pos_aisle: 'Aisle',
        comp_pos_middle: 'Middle',
        comp_pos_solo: 'Solo (window & aisle)',
        comp_facing_fwd: 'Facing forward',
        comp_facing_bwd: 'Facing backward',
        comp_facing_side: 'Facing aisle',
        comp_feat_table: 'With table',
        comp_feat_compartment: 'Compartment',
        comp_feat_bistro: 'Dining table',
        comp_feat_power: 'Power outlet',
        comp_feat_wifi: 'Wi-Fi',
        comp_feat_screen: 'Screen',
        comp_feat_quiet: 'Quiet zone',
        comp_feat_kids: 'Kids zone',
        comp_am_tally_1: '1st class',
        comp_am_tally_2: '2nd class',
        comp_am_armchair: 'Comfort seating',
        comp_am_pedal_bike: 'Bicycle spaces',
        comp_am_wc: 'Restroom',
        comp_am_accessible: 'Wheelchair accessible',
        comp_am_child_care: 'Kids area',
        comp_am_volume_off: 'Quiet zone',
        comp_am_restaurant: 'Bistro / dining',
        comp_am_utensils: 'Bistro / dining',
        comp_am_wifi: 'Wi-Fi',
        comp_am_power: 'Power outlets',
        copy_connection_code: 'Copy connection code',
        copied: 'Copied!',
        cl_title: 'Vehicle layout',
        cl_front: 'Direction of travel',
        cl_seat_standard: 'Standard seat',
        cl_seat_priority: 'Priority seat',
        cl_seat_fold: 'Folding seat',
        cl_facing_right: 'Facing right',
        cl_facing_left: 'Facing left',
        cl_seat_generic: 'Seat'
    }
};

function t(key, vars) {
    let str = TRANSLATIONS[currentLang]?.[key] ?? TRANSLATIONS.cs[key] ?? key;
    if (vars) {
        for (const [k, v] of Object.entries(vars)) {
            str = str.replaceAll(`{${k}}`, String(v));
        }
    }
    return str;
}

const COOLICON_MAP = {
    accessible: 'wheelchair', add_location_alt: 'map_pin_plus', airline_seat_recline_normal: 'armchair',
    airline_seat_recline_extra: 'armchair', alt_route: 'route', bedtime: 'moon', business: 'building_office',
    call: 'phone_call', check: 'check', close: 'close', commute: 'bus', directions_bus: 'bus',
    directions_run: 'running', directions_walk: 'footprints', directions_transit: 'bus', download: 'download',
    error: 'circle_warning', event_note: 'calendar', expand_less: 'chevron_up', expand_more: 'chevron_down',
    handshake: 'handshake', hexagon: 'hexagon', home: 'house', hourglass_top: 'hourglass', info: 'circle_info',
    layers: 'layers', location_city: 'city', location_on: 'map_pin', login: 'log_in', logout: 'log_out',
    map: 'map', payments: 'banknote', pedal_bike: 'bike', report_problem: 'triangle_warning', schedule: 'clock',
    search: 'search', star: 'star', star_filled: 'star_filled', subway: 'subway', swap_horiz: 'arrow_left_right',
    train: 'train', tram: 'tram', transfer_within_a_station: 'repeat', trip_origin: 'circle_dot', tune: 'slider',
    warning: 'triangle_warning', work: 'briefcase', wifi: 'wifi', power: 'plug', restaurant: 'utensils',
    volume_off: 'volume_off', confirmation_number: 'ticket', child_care: 'baby', ac_unit: 'snowflake',
    router: 'router', wc: 'toilet', tally_1: 'tally_1', tally_2: 'tally_2',
    armchair: 'armchair', utensils: 'utensils'
};
function ci(name, extraCls = '', title = '') {
    const id = COOLICON_MAP[name] || name || 'circle_info';
    const cls = extraCls ? `icon ${extraCls}` : 'icon';
    const t = title ? ` title="${escapeHtml(title)}"` : '';
    return `<svg class="${cls}"${t} aria-hidden="true"><use href="coolicons.svg#ci-${id}"></use></svg>`;
}
function setCi(el, name) {
    if (!el) return;
    const id = COOLICON_MAP[name] || name || 'circle_info';
    const use = el.querySelector('use');
    if (use) use.setAttribute('href', `coolicons.svg#ci-${id}`);
}

const fromInput = document.getElementById('from-input');
const toInput = document.getElementById('to-input');
const viaInput = document.getElementById('via-input');
const fromDropdown = document.getElementById('from-dropdown');
const toDropdown = document.getElementById('to-dropdown');
const viaDropdown = document.getElementById('via-dropdown');
const viaChips = document.getElementById('via-chips');
const swapBtn = document.getElementById('swap-btn');
const departureInput = document.getElementById('departure-input');
const modeSelect = document.getElementById('mode-select');
const ageSelect = document.getElementById('age-select');
const walkSelect = document.getElementById('walk-select');
const transferSelect = document.getElementById('transfer-select');
const wheelchairCheck = document.getElementById('wheelchair-check');
const maxTransfersSelect = document.getElementById('max-transfers-select');
const walkSpeedSelect = document.getElementById('walk-speed-select');
const bikesCheck = document.getElementById('bikes-check');
const runningCheck = document.getElementById('running-check');
const modeChipsGroup = document.getElementById('mode-chips-group');
const resetFiltersBtn = document.getElementById('reset-filters-btn');
const nowBtn = document.getElementById('now-btn');
const countSelect = document.getElementById('count-select');
const filtersToggleBtn = document.getElementById('filters-toggle-btn');
const filtersPanel = document.getElementById('filters-panel');
const filtersDot = document.getElementById('filters-dot');
const recentWrap = document.getElementById('recent-wrap');
const recentList = document.getElementById('recent-list');
const searchForm = document.getElementById('search-form');
const searchBtn = document.getElementById('search-btn');
const errorBanner = document.getElementById('error-banner');
const errorText = document.getElementById('error-text');
const resultsMeta = document.getElementById('results-meta');
const resultsList = document.getElementById('results-list');
const earlierWrap = document.getElementById('earlier-wrap');
const earlierBtn = document.getElementById('earlier-btn');
const laterWrap = document.getElementById('later-wrap');
const laterBtn = document.getElementById('later-btn');
const timetableStatusText = document.getElementById('timetable-status-text');
const mapModal = document.getElementById('map-modal');
const mapBackdrop = document.getElementById('map-backdrop');
const mapCloseBtn = document.getElementById('map-close-btn');
const mapZonesBtn = document.getElementById('map-zones-btn');
const mapPidBtn = document.getElementById('map-pid-btn');
const mapIdsJmkBtn = document.getElementById('map-idsjmk-btn');
const mapIdolBtn = document.getElementById('map-idol-btn');
const mapMetroBtn = document.getElementById('map-metro-btn');
const mapModalTitle = document.getElementById('map-modal-title');
const mapModalSubtitle = document.getElementById('map-modal-subtitle');
const legendWalk = document.getElementById('legend-walk');
const legendIredo = document.getElementById('legend-iredo');
const legendPid = document.getElementById('legend-pid');
const legendIdsJmk = document.getElementById('legend-idsjmk');
const legendIdol = document.getElementById('legend-idol');
const legendMetro = document.getElementById('legend-metro');
const pricingModal = document.getElementById('pricing-modal');
const pricingBackdrop = document.getElementById('pricing-backdrop');
const pricingCloseBtn = document.getElementById('pricing-close-btn');
const pricingModalTitle = document.getElementById('pricing-modal-title');
const pricingModalSubtitle = document.getElementById('pricing-modal-subtitle');
const pricingModalBody = document.getElementById('pricing-modal-body');
const tripInfoModal = document.getElementById('trip-info-modal');
const tripInfoBackdrop = document.getElementById('trip-info-backdrop');
const tripInfoCloseBtn = document.getElementById('trip-info-close-btn');
const tripInfoIcon = document.getElementById('trip-info-icon');
const tripInfoLabel = document.getElementById('trip-info-label');
const tripInfoDirection = document.getElementById('trip-info-direction');
const tripInfoBody = document.getElementById('trip-info-body');

const RECENT_KEY = 'opentransit_recent_routes_v1';
const FAVORITES_KEY = 'opentransit_favorite_routes_v1';
const QUICK_PLACES_KEY = 'opentransit_quick_places_v1';
const homeShortcutBtn = document.getElementById('home-shortcut-btn');
const homeShortcutLabel = document.getElementById('home-shortcut-label');
const workShortcutBtn = document.getElementById('work-shortcut-btn');
const workShortcutLabel = document.getElementById('work-shortcut-label');
const pinRouteBtn = document.getElementById('pin-route-btn');
const pinRouteIcon = document.getElementById('pin-route-icon');
const pinRouteLabel = document.getElementById('pin-route-label');
const favoritesWrap = document.getElementById('favorites-wrap');
const favoritesList = document.getElementById('favorites-list');
const tripInfoCache = new Map();
const COUNTRY_KEY = 'opentransit_country_v1';
const COUNTRIES = {
    cz: {
        code: 'cz',
        nameKey: 'country_cz',
        isBeta: false,
        fromPlaceholderKey: 'placeholder_cz_from',
        toPlaceholderKey: 'placeholder_cz_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="24" height="8" fill="#ffffff"/><rect y="8" width="24" height="8" fill="#ff002b"/><polygon points="0,0 12,8 0,16" fill="#0044ff"/></svg>'
    },
    sk: {
        code: 'sk',
        nameKey: 'country_sk',
        isBeta: true,
        fromPlaceholderKey: 'placeholder_sk_from',
        toPlaceholderKey: 'placeholder_sk_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="24" height="5.33" fill="#ffffff"/><rect y="5.33" width="24" height="5.34" fill="#0044ff"/><rect y="10.67" width="24" height="5.33" fill="#ff002b"/><path d="M4.6,3.8 H10.4 V7.9 C10.4,10.2 7.5,11.6 7.5,11.6 C7.5,11.6 4.6,10.2 4.6,7.9 Z" fill="#ff002b" stroke="#ffffff" stroke-width="0.65"/><path d="M5.1,9.3 Q5.9,8.3 6.6,9.0 Q7.5,7.9 8.4,9.0 Q9.1,8.3 9.9,9.3 C9.4,10.4 7.5,11.2 7.5,11.2 C7.5,11.2 5.6,10.4 5.1,9.3 Z" fill="#0044ff"/><rect x="7.05" y="4.6" width="0.9" height="4.2" fill="#ffffff"/><rect x="6.1" y="5.55" width="2.8" height="0.75" fill="#ffffff"/><rect x="5.7" y="6.85" width="3.6" height="0.8" fill="#ffffff"/></svg>'
    },
    nl: {
        code: 'nl',
        nameKey: 'country_nl',
        isBeta: true,
        fromPlaceholderKey: 'placeholder_nl_from',
        toPlaceholderKey: 'placeholder_nl_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#0044ff"/></svg>'
    },
    ch: {
        code: 'ch',
        nameKey: 'country_ch',
        isBeta: true,
        isSquareFlag: true,
        fromPlaceholderKey: 'placeholder_ch_from',
        toPlaceholderKey: 'placeholder_ch_to',
        flagSvg: '<svg viewBox="0 0 16 16" xmlns="http://www.w3.org/2000/svg"><rect width="16" height="16" fill="#ff002b"/><rect x="6.5" y="3" width="3" height="10" fill="#ffffff"/><rect x="3" y="6.5" width="10" height="3" fill="#ffffff"/></svg>'
    },
    lu: {
        code: 'lu',
        nameKey: 'country_lu',
        isBeta: true,
        fromPlaceholderKey: 'placeholder_lu_from',
        toPlaceholderKey: 'placeholder_lu_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#008cff"/></svg>'
    },
    dk: {
        code: 'dk',
        nameKey: 'country_dk',
        isBeta: true,
        fromPlaceholderKey: 'placeholder_dk_from',
        toPlaceholderKey: 'placeholder_dk_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="24" height="16" fill="#ff002b"/><rect x="7" width="3" height="16" fill="#ffffff"/><rect y="6.5" width="24" height="3" fill="#ffffff"/></svg>'
    },
    ee: {
        code: 'ee',
        nameKey: 'country_ee',
        isBeta: true,
        fromPlaceholderKey: 'placeholder_ee_from',
        toPlaceholderKey: 'placeholder_ee_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="24" height="5.33" fill="#0044ff"/><rect y="5.33" width="24" height="5.34" fill="#101012"/><rect y="10.67" width="24" height="5.33" fill="#ffffff"/></svg>'
    },
    ie: {
        code: 'ie',
        nameKey: 'country_ie',
        isBeta: true,
        fromPlaceholderKey: 'placeholder_ie_from',
        toPlaceholderKey: 'placeholder_ie_to',
        flagSvg: '<svg viewBox="0 0 24 16" xmlns="http://www.w3.org/2000/svg"><rect width="8" height="16" fill="#00ff66"/><rect x="8" width="8" height="16" fill="#ffffff"/><rect x="16" width="8" height="16" fill="#ff5514"/></svg>'
    }
};
let selectedCountry = COUNTRIES[localStorage.getItem(COUNTRY_KEY)] ? localStorage.getItem(COUNTRY_KEY) : 'cz';
let selectedFrom = null;
let selectedTo = null;
let selectedVias = [];
let currentSearchState = null;
let refreshCountryUi = () => {};

function initCountryPicker() {
    const btn = document.getElementById('country-btn');
    const menu = document.getElementById('country-menu');
    const btnFlag = document.getElementById('country-btn-flag');
    const btnLabel = document.getElementById('country-btn-label');
    const btnBeta = document.getElementById('country-btn-beta');
    if (!btn || !menu) return;

    function applyCountryUi(clearInputs) {
        const cfg = COUNTRIES[selectedCountry] || COUNTRIES.cz;
        btnFlag.innerHTML = cfg.flagSvg;
        btnFlag.classList.toggle('country-flag-square', !!cfg.isSquareFlag);
        btnLabel.textContent = t(cfg.nameKey);
        btnBeta.classList.toggle('hidden', !cfg.isBeta);
        fromInput.placeholder = t(cfg.fromPlaceholderKey);
        toInput.placeholder = t(cfg.toPlaceholderKey);
        menu.querySelectorAll('.country-option').forEach(opt => {
            opt.classList.toggle('active', opt.dataset.country === cfg.code);
        });
        if (clearInputs) {
            selectedFrom = null;
            selectedTo = null;
            selectedVias = [];
            currentSearchState = null;
            fromInput.value = '';
            toInput.value = '';
            viaInput.value = '';
            viaChips.innerHTML = '';
            resultsList.innerHTML = '';
            resultsMeta.classList.add('hidden');
            earlierWrap.classList.add('hidden');
            laterWrap.classList.add('hidden');
            errorBanner.classList.add('hidden');
        }
    }

    refreshCountryUi = () => applyCountryUi(false);

    btn.addEventListener('click', (e) => {
        e.stopPropagation();
        const open = menu.classList.toggle('hidden') === false;
        btn.setAttribute('aria-expanded', String(open));
    });

    menu.querySelectorAll('.country-option').forEach(opt => {
        opt.addEventListener('click', () => {
            const code = opt.dataset.country;
            if (code && COUNTRIES[code] && code !== selectedCountry) {
                selectedCountry = code;
                localStorage.setItem(COUNTRY_KEY, code);
                applyCountryUi(true);
            }
            menu.classList.add('hidden');
            btn.setAttribute('aria-expanded', 'false');
        });
    });

    document.addEventListener('click', (e) => {
        if (!menu.classList.contains('hidden') && !btn.contains(e.target) && !menu.contains(e.target)) {
            menu.classList.add('hidden');
            btn.setAttribute('aria-expanded', 'false');
        }
    });

    applyCountryUi(false);
}
initCountryPicker();
const tripStopsCache = new Map();
let routeMap = null;
let zonesLayerGroup = null;
let pidZonesLayerGroup = null;
let idsJmkZonesLayerGroup = null;
let idolZonesLayerGroup = null;
let metroLayerGroup = null;
let routeLayerGroup = null;
let showIredoZones = true;
let showPidZones = true;
let showIdsJmkZones = true;
let showIdolZones = true;
let showMetroLines = true;
let activeJourneyTariff = null;
let activeJourneyPidTariff = null;
let activeJourneyIdsJmkTariff = null;
let activeJourneyIdolZones = null;

function setNow() {
    const now = new Date();
    const pad = n => String(n).padStart(2, '0');
    departureInput.value = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}T${pad(now.getHours())}:${pad(now.getMinutes())}`;
}

function showError(msg) {
    errorText.textContent = msg;
    errorBanner.classList.remove('hidden');
}

function hideError() {
    errorBanner.classList.add('hidden');
}

function formatDuration(minutes) {
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    if (currentLang === 'en') {
        return h > 0 ? `${h}h ${m} min` : `${m} min`;
    }
    return h > 0 ? `${h} hod ${m} min` : `${m} min`;
}

function formatTransfers(count) {
    const n = Number(count) || 0;
    if (n === 0) return t('direct');
    if (n === 1) return t('transfer_1');
    if (n >= 2 && n <= 4) return t('transfers_few', { n });
    return t('transfers_many', { n });
}

function formatPrice(val) {
    if (currentLang === 'en') {
        return `${Number(val).toFixed(2)} CZK`;
    }
    return `${Number(val).toFixed(2).replace('.', ',')} Kč`;
}

function escapeHtml(str) {
    return String(str ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

function getSelectedModes() {
    if (!modeChipsGroup) return ['train', 'bus', 'tram', 'metro'];
    return [...modeChipsGroup.querySelectorAll('.mode-chip.active')].map(b => b.dataset.mode);
}

function appendExtraFilterParams(params) {
    const activeModes = getSelectedModes();
    if (activeModes.length > 0 && activeModes.length < 4) {
        params.set('modes', activeModes.join(','));
    }
    if (maxTransfersSelect && Number(maxTransfersSelect.value) >= 0) {
        params.set('maxTransfers', maxTransfersSelect.value);
    }
    if (walkSpeedSelect && walkSpeedSelect.value !== '1.0') {
        params.set('walkSpeed', walkSpeedSelect.value);
    }
    if (bikesCheck && !bikesCheck.checked) {
        params.set('includeBikes', 'false');
    }
    if (runningCheck && !runningCheck.checked) {
        params.set('includeRunning', 'false');
    }
}

function updateFiltersDot() {
    const dirty = countSelect.value !== '3'
        || walkSelect.value !== '15'
        || transferSelect.value !== '2'
        || wheelchairCheck.checked
        || (maxTransfersSelect && maxTransfersSelect.value !== '-1')
        || (walkSpeedSelect && walkSpeedSelect.value !== '1.0')
        || (bikesCheck && !bikesCheck.checked)
        || (runningCheck && !runningCheck.checked)
        || getSelectedModes().length < 4;
    filtersDot.classList.toggle('hidden', !dirty);
    if (resetFiltersBtn) resetFiltersBtn.classList.toggle('hidden', !dirty);
}

filtersToggleBtn.addEventListener('click', () => {
    const isOpen = filtersPanel.classList.toggle('open');
    filtersToggleBtn.setAttribute('aria-expanded', String(isOpen));
});

[countSelect, walkSelect, transferSelect, wheelchairCheck, maxTransfersSelect, walkSpeedSelect, bikesCheck, runningCheck].filter(Boolean).forEach(el => {
    el.addEventListener('change', updateFiltersDot);
});

if (modeChipsGroup) {
    modeChipsGroup.querySelectorAll('.mode-chip').forEach(btn => {
        btn.addEventListener('click', () => {
            const activeCount = modeChipsGroup.querySelectorAll('.mode-chip.active').length;
            if (btn.classList.contains('active') && activeCount <= 1) return;
            btn.classList.toggle('active');
            updateFiltersDot();
        });
    });
}

if (resetFiltersBtn) {
    resetFiltersBtn.addEventListener('click', () => {
        countSelect.value = '3';
        walkSelect.value = '15';
        transferSelect.value = '2';
        wheelchairCheck.checked = false;
        if (maxTransfersSelect) maxTransfersSelect.value = '-1';
        if (walkSpeedSelect) walkSpeedSelect.value = '1.0';
        if (bikesCheck) bikesCheck.checked = true;
        if (runningCheck) runningCheck.checked = true;
        if (modeChipsGroup) modeChipsGroup.querySelectorAll('.mode-chip').forEach(b => b.classList.add('active'));
        updateFiltersDot();
    });
}

function setupAutocomplete(input, dropdown, onSelect) {
    let timer = null;
    let currentItems = [];
    let activeIdx = -1;

    function closeDropdown() {
        dropdown.classList.add('hidden');
        dropdown.innerHTML = '';
        currentItems = [];
        activeIdx = -1;
    }

    function updateHighlight() {
        const nodes = dropdown.querySelectorAll('.autocomplete-item');
        nodes.forEach((n, i) => n.classList.toggle('active', i === activeIdx));
        if (activeIdx >= 0 && nodes[activeIdx]) {
            nodes[activeIdx].scrollIntoView({ block: 'nearest' });
        }
    }

    function selectItem(idx) {
        const item = currentItems[idx];
        if (!item) return;
        input.value = item.name;
        onSelect(item);
        closeDropdown();
    }

    input.addEventListener('input', () => {
        onSelect(null);
        clearTimeout(timer);
        const q = input.value.trim();
        if (q.length < 2) {
            closeDropdown();
            return;
        }

        timer = setTimeout(async () => {
            try {
                const res = await fetch(`/api/stops?q=${encodeURIComponent(q)}&limit=10&country=${encodeURIComponent(selectedCountry)}`);
                if (!res.ok) return;
                const items = await res.json();
                if (!items.length) {
                    closeDropdown();
                    return;
                }

                currentItems = items;
                activeIdx = 0;

                const stopTypeMeta = (tType) => {
                    switch (tType) {
                        case 'city':  return { icon: 'location_city', cls: 'stop-type-city', label: t('city_label') };
                        case 'train': return { icon: 'train', cls: 'stop-type-train', label: '' };
                        case 'metro': return { icon: 'subway', cls: 'stop-type-metro', label: '' };
                        case 'tram':  return { icon: 'tram', cls: 'stop-type-tram', label: '' };
                        default:      return { icon: 'directions_bus', cls: 'stop-type-bus', label: '' };
                    }
                };

                dropdown.innerHTML = items.map((s, idx) => {
                    const meta = stopTypeMeta(s.stopType);
                    const badge = s.stopType === 'city'
                        ? `<span class="city-chip">${escapeHtml(t('city_stops_chip', { count: s.stopCount }))}</span>`
                        : (s.zoneId ? `<span class="zone-chip">${escapeHtml(s.zoneId)}</span>` : '');
                    const flagHtml = renderForeignFlag(s);
                    return `
                        <div class="autocomplete-item${idx === 0 ? ' active' : ''}" data-idx="${idx}">
                            <span class="autocomplete-main">
                                ${ci(meta.icon, `autocomplete-type-icon ${meta.cls}`)}
                                <span>${escapeHtml(s.name)}</span>
                                ${flagHtml}
                            </span>
                            ${badge}
                        </div>
                    `;
                }).join('');

                dropdown.querySelectorAll('.autocomplete-item').forEach(el => {
                    el.addEventListener('mousedown', e => {
                        e.preventDefault();
                        selectItem(Number(el.dataset.idx));
                    });
                });

                dropdown.classList.remove('hidden');
            } catch {
                // ignore transient errors
            }
        }, 160);
    });

    input.addEventListener('keydown', e => {
        if (dropdown.classList.contains('hidden') || !currentItems.length) return;

        if (e.key === 'ArrowDown') {
            e.preventDefault();
            activeIdx = (activeIdx + 1) % currentItems.length;
            updateHighlight();
        } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            activeIdx = (activeIdx - 1 + currentItems.length) % currentItems.length;
            updateHighlight();
        } else if (e.key === 'Enter' && activeIdx >= 0) {
            e.preventDefault();
            selectItem(activeIdx);
        } else if (e.key === 'Escape') {
            e.preventDefault();
            closeDropdown();
        }
    });

    input.addEventListener('blur', () => {
        setTimeout(closeDropdown, 150);
    });
}

setupAutocomplete(fromInput, fromDropdown, item => { selectedFrom = item; });
setupAutocomplete(toInput, toDropdown, item => { selectedTo = item; });
setupAutocomplete(viaInput, viaDropdown, item => {
    if (!item) return;
    if (!selectedVias.some(v => v.index === item.index)) {
        selectedVias.push({ index: item.index, name: item.name });
        renderViaChips();
    }
    viaInput.value = '';
});

function renderViaChips() {
    viaChips.innerHTML = selectedVias.map((v, i) => `
        <span class="via-chip">
            <span>${escapeHtml(t('via_prefix', { name: v.name }))}</span>
            <button type="button" class="via-chip-remove" data-via-idx="${i}" aria-label="${escapeHtml(t('remove'))}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-close"></use></svg></button>
        </span>
    `).join('');

    viaChips.querySelectorAll('.via-chip-remove').forEach(btn => {
        btn.addEventListener('click', () => {
            selectedVias.splice(Number(btn.dataset.viaIdx), 1);
            renderViaChips();
        });
    });
}

swapBtn.addEventListener('click', () => {
    swapBtn.classList.toggle('swapped');
    const tmpVal = fromInput.value;
    fromInput.value = toInput.value;
    toInput.value = tmpVal;

    const tmpSel = selectedFrom;
    selectedFrom = selectedTo;
    selectedTo = tmpSel;
});

nowBtn.addEventListener('click', setNow);

function renderSkeletons() {
    resultsList.innerHTML = [0, 1].map(() => `
        <div class="card skeleton-card">
            <div class="skeleton-line" style="width:45%;height:26px"></div>
            <div class="skeleton-line" style="width:100%;height:74px"></div>
            <div class="skeleton-line" style="width:70%;height:18px"></div>
        </div>
    `).join('');
}

function loadRecentRoutes() {
    try {
        return JSON.parse(localStorage.getItem(RECENT_KEY) || '[]');
    } catch {
        return [];
    }
}

function loadFavoriteRoutes() {
    try { return JSON.parse(localStorage.getItem(FAVORITES_KEY) || '[]'); }
    catch { return []; }
}

function saveFavoriteRoutes(list) {
    localStorage.setItem(FAVORITES_KEY, JSON.stringify(list.slice(0, 8)));
    renderFavoriteRoutes();
    updatePinButtonState();
}

function isRoutePinned(from, to) {
    if (!from || !to) return false;
    return loadFavoriteRoutes().some(r => r.from.index === from.index && r.to.index === to.index);
}

function updatePinButtonState() {
    if (!pinRouteBtn) return;
    if (!selectedFrom || !selectedTo) {
        pinRouteBtn.classList.add('hidden');
        return;
    }
    pinRouteBtn.classList.remove('hidden');
    const pinned = isRoutePinned(selectedFrom, selectedTo);
    pinRouteBtn.classList.toggle('pinned', pinned);
    setCi(pinRouteIcon, pinned ? 'star_filled' : 'star');
    pinRouteLabel.textContent = pinned ? t('pinned_route') : t('pin_route');
}

function renderFavoriteRoutes() {
    if (!favoritesWrap || !favoritesList) return;
    const list = loadFavoriteRoutes();
    if (!list.length) {
        favoritesWrap.classList.add('hidden');
        return;
    }
    favoritesWrap.classList.remove('hidden');
    favoritesList.innerHTML = list.map((r, i) => `
        <button type="button" class="recent-chip" data-fav-idx="${i}">
            ★ ${escapeHtml(r.from.name)} → ${escapeHtml(r.to.name)}
        </button>
    `).join('');
    favoritesList.querySelectorAll('.recent-chip').forEach(btn => {
        btn.addEventListener('click', () => {
            const item = list[Number(btn.dataset.favIdx)];
            if (!item) return;
            selectedFrom = item.from;
            selectedTo = item.to;
            fromInput.value = item.from.name;
            toInput.value = item.to.name;
            updatePinButtonState();
            runSearch();
        });
    });
}

function loadQuickPlaces() {
    try { return JSON.parse(localStorage.getItem(QUICK_PLACES_KEY) || '{}'); }
    catch { return {}; }
}

function renderQuickPlaces() {
    const places = loadQuickPlaces();
    if (homeShortcutLabel) {
        homeShortcutLabel.textContent = places.home ? t('home_with_name', { name: places.home.name }) : t('set_home');
    }
    if (workShortcutLabel) {
        workShortcutLabel.textContent = places.work ? t('work_with_name', { name: places.work.name }) : t('set_work');
    }
}

function handleQuickPlaceClick(slot, labelKey) {
    const places = loadQuickPlaces();
    const existing = places[slot];
    if (!existing) {
        const candidate = selectedTo || selectedFrom;
        if (!candidate) {
            alert(t('quick_place_alert', { label: t(labelKey) }));
            return;
        }
        places[slot] = { index: candidate.index, name: candidate.name };
        localStorage.setItem(QUICK_PLACES_KEY, JSON.stringify(places));
        renderQuickPlaces();
        return;
    }
    selectedTo = existing;
    toInput.value = existing.name;
    updatePinButtonState();
    if (selectedFrom) runSearch();
}

homeShortcutBtn?.addEventListener('click', () => handleQuickPlaceClick('home', 'set_home'));
workShortcutBtn?.addEventListener('click', () => handleQuickPlaceClick('work', 'set_work'));
homeShortcutBtn?.addEventListener('contextmenu', e => {
    e.preventDefault();
    const places = loadQuickPlaces();
    delete places.home;
    localStorage.setItem(QUICK_PLACES_KEY, JSON.stringify(places));
    renderQuickPlaces();
});
workShortcutBtn?.addEventListener('contextmenu', e => {
    e.preventDefault();
    const places = loadQuickPlaces();
    delete places.work;
    localStorage.setItem(QUICK_PLACES_KEY, JSON.stringify(places));
    renderQuickPlaces();
});
pinRouteBtn?.addEventListener('click', () => {
    if (!selectedFrom || !selectedTo) return;
    const list = loadFavoriteRoutes();
    if (isRoutePinned(selectedFrom, selectedTo)) {
        saveFavoriteRoutes(list.filter(r => !(r.from.index === selectedFrom.index && r.to.index === selectedTo.index)));
    } else {
        list.unshift({
            from: { index: selectedFrom.index, name: selectedFrom.name },
            to: { index: selectedTo.index, name: selectedTo.name }
        });
        saveFavoriteRoutes(list);
    }
});

function saveRecentRoute(from, to) {
    const list = loadRecentRoutes().filter(r => !(r.from.index === from.index && r.to.index === to.index));
    list.unshift({
        from: { index: from.index, name: from.name },
        to: { index: to.index, name: to.name }
    });
    localStorage.setItem(RECENT_KEY, JSON.stringify(list.slice(0, 5)));
    renderRecentRoutes();
    updatePinButtonState();
}

function renderRecentRoutes() {
    const list = loadRecentRoutes();
    if (!list.length) {
        recentWrap.classList.add('hidden');
        return;
    }
    recentWrap.classList.remove('hidden');
    recentList.innerHTML = list.map((r, i) => `
        <button type="button" class="recent-chip" data-recent-idx="${i}">
            ${escapeHtml(r.from.name)} → ${escapeHtml(r.to.name)}
        </button>
    `).join('');

    recentList.querySelectorAll('.recent-chip').forEach(btn => {
        btn.addEventListener('click', () => {
            const item = list[Number(btn.dataset.recentIdx)];
            if (!item) return;
            selectedFrom = item.from;
            selectedTo = item.to;
            fromInput.value = item.from.name;
            toInput.value = item.to.name;
            runSearch();
        });
    });
}

function syncUrlState() {
    if (!selectedFrom || !selectedTo) return;
    const params = new URLSearchParams({
        from: selectedFrom.index,
        fromName: selectedFrom.name,
        to: selectedTo.index,
        toName: selectedTo.name,
        departure: departureInput.value,
        mode: modeSelect.value,
        maxWalk: walkSelect.value,
        minTransfer: transferSelect.value,
        wheelchair: String(wheelchairCheck.checked),
        count: countSelect.value
    });
    if (selectedVias.length) {
        params.set('via', selectedVias.map(v => v.index).join(','));
        params.set('viaNames', selectedVias.map(v => v.name).join('|'));
    }
    history.replaceState(null, '', `?${params.toString()}`);
}

async function resolveStopIfNeeded(input, selected) {
    if (selected) return selected;
    const q = input.value.trim();
    if (!q) return null;
    const res = await fetch(`/api/stops?q=${encodeURIComponent(q)}&limit=1&country=${encodeURIComponent(selectedCountry)}`);
    if (!res.ok) return null;
    const items = await res.json();
    if (!items.length) return null;
    input.value = items[0].name;
    return items[0];
}

searchForm.addEventListener('submit', e => {
    e.preventDefault();
    runSearch();
});

async function runSearch() {
    hideError();
    resultsMeta.classList.add('hidden');
    earlierWrap.classList.add('hidden');
    laterWrap.classList.add('hidden');

    searchBtn.disabled = true;
    const searchIcon = searchBtn.querySelector('.icon');
    searchIcon.textContent = 'progress_activity';
    searchIcon.classList.add('spin');
    renderSkeletons();

    try {
        selectedFrom = await resolveStopIfNeeded(fromInput, selectedFrom);
        selectedTo = await resolveStopIfNeeded(toInput, selectedTo);

        if (!selectedFrom || !selectedTo) {
            resultsList.innerHTML = '';
            showError(t('err_invalid_stops'));
            return;
        }

        syncUrlState();
        saveRecentRoute(selectedFrom, selectedTo);

        const baseDateStr = departureInput.value.slice(0, 10);
        const params = new URLSearchParams({
            from: selectedFrom.index,
            to: selectedTo.index,
            departure: departureInput.value,
            mode: modeSelect.value,
            maxWalk: walkSelect.value,
            minTransfer: transferSelect.value,
            wheelchair: wheelchairCheck.checked,
            count: countSelect.value,
            country: selectedCountry
        });
        if (selectedVias.length) {
            params.set('via', selectedVias.map(v => v.index).join(','));
        }
        appendExtraFilterParams(params);

        const res = await fetch(`/api/routes?${params}`);
        if (!res.ok) {
            resultsList.innerHTML = '';
            showError(t('err_search_failed'));
            return;
        }

        const data = await res.json();
        data.baseDateStr = baseDateStr;
        currentSearchState = data;
        renderResults(data);
    } catch {
        resultsList.innerHTML = '';
        showError(t('err_server'));
    } finally {
        searchBtn.disabled = false;
        searchIcon.textContent = 'search';
        searchIcon.classList.remove('spin');
    }
}

function parseTimeToLocalIso(baseDateStr, timeStr, deltaMinutes) {
    const match = /^(\d{2}):(\d{2})(?:\s*\(\+(\d+)d\))?$/.exec(timeStr.trim());
    if (!match) return departureInput.value;
    const h = Number(match[1]);
    const m = Number(match[2]);
    const extraDays = match[3] ? Number(match[3]) : 0;

    const dt = new Date(`${baseDateStr}T00:00:00`);
    dt.setMinutes(extraDays * 1440 + h * 60 + m + deltaMinutes);
    const pad = n => String(n).padStart(2, '0');
    return `${dt.getFullYear()}-${pad(dt.getMonth() + 1)}-${pad(dt.getDate())}T${pad(dt.getHours())}:${pad(dt.getMinutes())}`;
}

earlierBtn.addEventListener('click', async () => {
    if (!currentSearchState?.journeys?.length) return;
    const first = currentSearchState.journeys[0];
    const targetIso = parseTimeToLocalIso(currentSearchState.baseDateStr, first.arrivalTime, -1);

    earlierBtn.disabled = true;
    try {
        const params = new URLSearchParams({
            from: currentSearchState.origin.index,
            to: currentSearchState.target.index,
            departure: targetIso,
            mode: 'arrive',
            maxWalk: walkSelect.value,
            minTransfer: transferSelect.value,
            wheelchair: wheelchairCheck.checked,
            count: 2,
            country: selectedCountry
        });
        if (selectedVias.length) params.set('via', selectedVias.map(v => v.index).join(','));
        const res = await fetch(`/api/routes?${params}`);
        if (!res.ok) return;
        const extra = await res.json();
        const existingKeys = new Set(currentSearchState.journeys.map(j => `${j.departureTime}|${j.arrivalTime}`));
        const fresh = (extra.journeys || []).filter(j => !existingKeys.has(`${j.departureTime}|${j.arrivalTime}`)).reverse();
        if (fresh.length) {
            currentSearchState.journeys = [...fresh, ...currentSearchState.journeys];
            renderResults(currentSearchState);
        }
    } finally {
        earlierBtn.disabled = false;
    }
});

laterBtn.addEventListener('click', async () => {
    if (!currentSearchState?.journeys?.length) return;
    const last = currentSearchState.journeys[currentSearchState.journeys.length - 1];
    const targetIso = parseTimeToLocalIso(currentSearchState.baseDateStr, last.departureTime, 1);

    laterBtn.disabled = true;
    try {
        const params = new URLSearchParams({
            from: currentSearchState.origin.index,
            to: currentSearchState.target.index,
            departure: targetIso,
            mode: 'depart',
            maxWalk: walkSelect.value,
            minTransfer: transferSelect.value,
            wheelchair: wheelchairCheck.checked,
            count: 2,
            country: selectedCountry
        });
        if (selectedVias.length) params.set('via', selectedVias.map(v => v.index).join(','));
        const res = await fetch(`/api/routes?${params}`);
        if (!res.ok) return;
        const extra = await res.json();
        const existingKeys = new Set(currentSearchState.journeys.map(j => `${j.departureTime}|${j.arrivalTime}`));
        const fresh = (extra.journeys || []).filter(j => !existingKeys.has(`${j.departureTime}|${j.arrivalTime}`));
        if (fresh.length) {
            currentSearchState.journeys = [...currentSearchState.journeys, ...fresh];
            renderResults(currentSearchState);
        }
    } finally {
        laterBtn.disabled = false;
    }
});

// Lightweight point-in-polygon European country detector for foreign stop flags
const COUNTRY_POLYGONS = {
    cz: [[50.17,12.09],[50.32,12.24],[50.45,12.95],[50.72,13.68],[50.87,14.23],[51.05,14.32],[50.83,14.82],[50.89,15.05],[50.76,15.54],[50.65,16.17],[50.35,16.40],[50.25,16.95],[50.38,17.25],[50.26,17.75],[49.94,18.32],[49.75,18.62],[49.55,18.85],[49.28,18.22],[48.95,17.90],[48.72,17.12],[48.62,16.94],[48.78,16.52],[48.80,15.65],[48.55,14.33],[48.83,13.84],[49.13,13.15],[49.45,12.65],[49.82,12.40]],
    nl: [[51.40,3.36],[51.98,4.08],[52.96,4.74],[53.47,6.15],[53.24,7.21],[52.64,7.06],[52.23,7.07],[51.84,6.16],[51.45,6.22],[51.14,6.16],[50.76,6.02],[50.75,5.67],[51.16,5.80],[51.28,5.48],[51.48,4.96],[51.45,4.28],[51.23,3.88]],
    sk: [[48.62,16.94],[48.72,17.12],[48.95,17.90],[49.28,18.22],[49.55,18.85],[49.61,19.47],[49.40,20.42],[49.38,21.52],[49.09,22.56],[48.41,22.16],[48.36,22.12],[48.34,21.82],[48.39,21.66],[48.44,21.56],[48.40,21.40],[48.525,21.27],[48.52,21.08],[48.54,20.78],[48.46,20.47],[48.29,20.35],[48.20,20.10],[48.15,19.95],[48.15,19.85],[48.14,19.68],[48.06,19.32],[48.05,18.95],[47.82,18.85],[47.78,18.73],[47.72,18.35],[47.73,18.13],[47.74,17.85],[47.76,17.75],[47.82,17.52],[48.01,17.16],[48.20,16.95]],
    at: [[47.55,9.53],[47.42,10.22],[47.57,11.65],[47.70,12.90],[48.55,13.84],[48.55,14.33],[48.80,15.65],[48.78,16.52],[48.62,16.94],[48.20,16.95],[48.01,17.16],[47.70,17.10],[47.00,16.48],[46.87,16.11],[46.65,15.30],[46.42,14.65],[46.52,13.71],[46.70,12.38],[47.00,11.50],[46.85,10.47]],
    be: [[51.10,2.54],[51.36,3.36],[51.23,3.88],[51.45,4.28],[51.48,4.96],[51.28,5.48],[51.16,5.80],[50.75,5.67],[50.76,6.02],[50.33,6.40],[50.13,6.14],[49.55,5.82],[49.50,5.47],[49.98,4.82],[50.33,4.15],[50.75,3.20]],
    lu: [[50.13,6.14],[50.18,6.02],[49.82,5.74],[49.55,5.82],[49.45,6.02],[49.47,6.37],[49.82,6.53]],
    hu: [[48.01,17.16],[47.82,17.52],[47.76,17.75],[47.74,17.85],[47.73,18.13],[47.72,18.35],[47.78,18.73],[47.82,18.85],[48.05,18.95],[48.06,19.32],[48.14,19.68],[48.15,19.85],[48.15,19.95],[48.20,20.10],[48.29,20.35],[48.46,20.47],[48.54,20.78],[48.52,21.08],[48.525,21.27],[48.40,21.40],[48.44,21.56],[48.39,21.66],[48.34,21.82],[48.36,22.12],[48.41,22.16],[48.00,22.90],[47.00,21.65],[46.17,20.26],[45.74,18.45],[46.25,17.05],[46.87,16.11],[47.70,17.10]],
    ch: [[47.55,9.53],[46.85,10.47],[46.24,10.12],[45.82,9.02],[46.00,7.80],[45.88,7.00],[46.15,5.96],[47.05,6.75],[47.58,7.59],[47.78,8.58]],
    de: [[54.92,8.42],[54.82,9.95],[54.00,14.28],[52.60,14.62],[51.27,15.04],[51.05,14.32],[50.87,14.23],[50.72,13.68],[50.45,12.95],[50.32,12.24],[50.17,12.09],[49.82,12.40],[49.45,12.65],[49.13,13.15],[48.83,13.84],[48.55,13.84],[47.70,12.90],[47.57,11.65],[47.42,10.22],[47.55,9.53],[47.78,8.58],[47.58,7.59],[48.97,8.23],[49.20,6.68],[49.47,6.37],[49.82,6.53],[50.13,6.14],[50.33,6.40],[50.76,6.02],[51.14,6.16],[51.45,6.22],[51.84,6.16],[52.23,7.07],[52.64,7.06],[53.24,7.21],[53.75,7.20],[53.95,8.70]],
    pl: [[54.84,18.30],[54.45,19.65],[54.36,22.79],[53.15,23.95],[52.10,23.62],[50.40,24.15],[49.00,22.85],[49.09,22.56],[49.38,21.52],[49.40,20.42],[49.61,19.47],[49.55,18.85],[49.75,18.62],[49.94,18.32],[50.26,17.75],[50.38,17.25],[50.25,16.95],[50.35,16.40],[50.65,16.17],[50.76,15.54],[50.89,15.05],[51.27,15.04],[52.60,14.62],[54.00,14.28],[54.45,16.20]],
    fr: [[51.09,2.54],[50.75,3.20],[50.33,4.15],[49.98,4.82],[49.50,5.47],[49.45,6.02],[49.47,6.37],[49.20,6.68],[48.97,8.23],[47.58,7.59],[47.05,6.75],[46.15,5.96],[45.88,7.00],[44.10,7.55],[43.30,5.40],[42.40,3.15],[43.35,-1.80],[48.50,-4.80],[50.90,1.55]],
    dk: [[57.75,10.60],[55.60,12.65],[54.56,11.95],[54.82,9.95],[54.92,8.42],[57.05,8.25]],
    gb: [[58.65,-5.00],[58.65,-2.00],[55.80,-1.80],[52.90,1.75],[51.10,1.45],[50.05,-5.70],[54.80,-5.50]],
    it: [[46.70,12.38],[46.52,13.71],[45.65,13.90],[44.00,12.60],[40.00,18.50],[37.90,15.65],[40.50,14.00],[44.40,8.90],[44.10,7.55],[45.88,7.00],[46.00,7.80],[45.82,9.02],[46.24,10.12],[46.85,10.47],[47.00,11.50]],
    si: [[46.87,16.11],[46.48,16.60],[45.55,15.30],[45.45,13.60],[46.52,13.71],[46.42,14.65],[46.65,15.30]],
    hr: [[46.48,16.60],[45.74,18.45],[45.20,19.40],[44.80,15.80],[42.40,18.50],[44.80,13.80],[45.45,13.60],[45.55,15.30]],
    ee: [[59.68,24.75],[59.45,28.20],[57.52,27.35],[57.88,24.36],[58.40,21.80],[59.10,22.00]],
    ie: [[55.38,-7.35],[54.05,-6.15],[52.20,-6.30],[51.45,-9.80],[53.50,-10.25],[55.15,-8.50]]
};

const COUNTRY_NAMES = {
    cz: { cs: 'Česko', en: 'Czechia' },
    nl: { cs: 'Nizozemsko', en: 'Netherlands' },
    de: { cs: 'Německo', en: 'Germany' },
    sk: { cs: 'Slovensko', en: 'Slovakia' },
    at: { cs: 'Rakousko', en: 'Austria' },
    pl: { cs: 'Polsko', en: 'Poland' },
    hu: { cs: 'Maďarsko', en: 'Hungary' },
    be: { cs: 'Belgie', en: 'Belgium' },
    lu: { cs: 'Lucembursko', en: 'Luxembourg' },
    fr: { cs: 'Francie', en: 'France' },
    ch: { cs: 'Švýcarsko', en: 'Switzerland' },
    gb: { cs: 'Velká Británie', en: 'United Kingdom' },
    dk: { cs: 'Dánsko', en: 'Denmark' },
    it: { cs: 'Itálie', en: 'Italy' },
    si: { cs: 'Slovinsko', en: 'Slovenia' },
    hr: { cs: 'Chorvatsko', en: 'Croatia' },
    ee: { cs: 'Estonsko', en: 'Estonia' },
    ie: { cs: 'Irsko', en: 'Ireland' }
};

function pointInPoly(lat, lon, poly) {
    let inside = false;
    for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
        const yi = poly[i][0], xi = poly[i][1];
        const yj = poly[j][0], xj = poly[j][1];
        const intersect = ((yi > lat) !== (yj > lat)) && (lon < (xj - xi) * (lat - yi) / (yj - yi) + xi);
        if (intersect) inside = !inside;
    }
    return inside;
}

function detectStopCountry(stop) {
    if (!stop) return null;
    const lat = Number(stop.latitude);
    const lon = Number(stop.longitude);
    if (!lat || !lon) return null;

    // Check selected country first so border stations inside the active country don't get flagged
    const primaryPoly = COUNTRY_POLYGONS[selectedCountry];
    if (primaryPoly && pointInPoly(lat, lon, primaryPoly)) return selectedCountry;

    for (const [code, poly] of Object.entries(COUNTRY_POLYGONS)) {
        if (code === selectedCountry) continue;
        if (pointInPoly(lat, lon, poly)) return code;
    }
    return null;
}

function flagSvgInner(code) {
    switch (code) {
        case 'cz': return '<rect width="24" height="8" fill="#ffffff"/><rect y="8" width="24" height="8" fill="#ff002b"/><polygon points="0,0 12,8 0,16" fill="#0044ff"/>';
        case 'nl': return '<rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#0044ff"/>';
        case 'de': return '<rect width="24" height="5.33" fill="#101012"/><rect y="5.33" width="24" height="5.34" fill="#ff002b"/><rect y="10.67" width="24" height="5.33" fill="#ffd000"/>';
        case 'at': return '<rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#ff002b"/>';
        case 'pl': return '<rect width="24" height="8" fill="#ffffff"/><rect y="8" width="24" height="8" fill="#ff002b"/>';
        case 'sk': return '<rect width="24" height="5.33" fill="#ffffff"/><rect y="5.33" width="24" height="5.34" fill="#0044ff"/><rect y="10.67" width="24" height="5.33" fill="#ff002b"/><path d="M4.6,3.8 H10.4 V7.9 C10.4,10.2 7.5,11.6 7.5,11.6 C7.5,11.6 4.6,10.2 4.6,7.9 Z" fill="#ff002b" stroke="#ffffff" stroke-width="0.65"/><path d="M5.1,9.3 Q5.9,8.3 6.6,9.0 Q7.5,7.9 8.4,9.0 Q9.1,8.3 9.9,9.3 C9.4,10.4 7.5,11.2 7.5,11.2 C7.5,11.2 5.6,10.4 5.1,9.3 Z" fill="#0044ff"/><rect x="7.05" y="4.6" width="0.9" height="4.2" fill="#ffffff"/><rect x="6.1" y="5.55" width="2.8" height="0.75" fill="#ffffff"/><rect x="5.7" y="6.85" width="3.6" height="0.8" fill="#ffffff"/>';
        case 'hu': return '<rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#00ff66"/>';
        case 'be': return '<rect width="8" height="16" fill="#101012"/><rect x="8" width="8" height="16" fill="#ffd000"/><rect x="16" width="8" height="16" fill="#ff002b"/>';
        case 'lu': return '<rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#008cff"/>';
        case 'fr': return '<rect width="8" height="16" fill="#0044ff"/><rect x="8" width="8" height="16" fill="#ffffff"/><rect x="16" width="8" height="16" fill="#ff002b"/>';
        case 'ch': return '<rect width="16" height="16" fill="#ff002b"/><rect x="6.5" y="3" width="3" height="10" fill="#ffffff"/><rect x="3" y="6.5" width="10" height="3" fill="#ffffff"/>';
        case 'gb': return '<rect width="24" height="16" fill="#0044ff"/><path d="M0,0 L24,16 M24,0 L0,16" stroke="#ffffff" stroke-width="3"/><path d="M0,0 L24,16 M24,0 L0,16" stroke="#ff002b" stroke-width="1.4"/><path d="M12,0 V16 M0,8 H24" stroke="#ffffff" stroke-width="4.5"/><path d="M12,0 V16 M0,8 H24" stroke="#ff002b" stroke-width="2.6"/>';
        case 'dk': return '<rect width="24" height="16" fill="#ff002b"/><rect x="7" width="3" height="16" fill="#ffffff"/><rect y="6.5" width="24" height="3" fill="#ffffff"/>';
        case 'it': return '<rect width="8" height="16" fill="#00ff66"/><rect x="8" width="8" height="16" fill="#ffffff"/><rect x="16" width="8" height="16" fill="#ff002b"/>';
        case 'si': return '<rect width="24" height="5.33" fill="#ffffff"/><rect y="5.33" width="24" height="5.34" fill="#0044ff"/><rect y="10.67" width="24" height="5.33" fill="#ff002b"/>';
        case 'hr': return '<rect width="24" height="5.33" fill="#ff002b"/><rect y="5.33" width="24" height="5.34" fill="#ffffff"/><rect y="10.67" width="24" height="5.33" fill="#0044ff"/>';
        case 'ee': return '<rect width="24" height="5.33" fill="#0044ff"/><rect y="5.33" width="24" height="5.34" fill="#101012"/><rect y="10.67" width="24" height="5.33" fill="#ffffff"/>';
        case 'ie': return '<rect width="8" height="16" fill="#00ff66"/><rect x="8" width="8" height="16" fill="#ffffff"/><rect x="16" width="8" height="16" fill="#ff5514"/>';
        default: return '';
    }
}

function renderForeignFlag(stop) {
    const code = detectStopCountry(stop);
    if (!code || code === selectedCountry) return '';
    const inner = flagSvgInner(code);
    if (!inner) return '';
    const label = COUNTRY_NAMES[code]?.[currentLang] || COUNTRY_NAMES[code]?.en || code.toUpperCase();
    const isSquare = code === 'ch';
    const vb = isSquare ? '0 0 16 16' : '0 0 24 16';
    const cls = isSquare ? 'stop-flag-badge stop-flag-square' : 'stop-flag-badge';
    return `<span class="${cls}" title="${escapeHtml(label)}" aria-label="${escapeHtml(label)}"><svg viewBox="${vb}" xmlns="http://www.w3.org/2000/svg">${inner}</svg></span>`;
}

function renderStopMeta(stop) {
    const parts = [];
    if (stop.platformCode) {
        parts.push(`<span class="platform-chip" title="${escapeHtml(t('platform_title'))}">${escapeHtml(stop.platformCode)}</span>`);
    }
    if (stop.zoneId) {
        parts.push(`<span class="stop-zone-chip" title="${escapeHtml(t('fare_zone_title'))}">${escapeHtml(stop.zoneId)}</span>`);
    }
    return parts.length ? `<span class="stop-badges">${parts.join('')}</span>` : '';
}

function getPragueMetroColor(trip) {
    if (!trip) return null;
    if (trip.routeType !== 1 && trip.routeType !== 401) return null;
    const raw = (trip.routeShortName || trip.shortName || '').trim().replace(/^metro\s+/i, '').toUpperCase();
    const isRet = (trip.agencyName || '').toUpperCase().includes('RET') || selectedCountry === 'nl';
    // Amsterdam GVB (OpenBlue Spectrum)
    if (raw === '50') return '#00FF66';
    if (raw === '51') return '#FF5514';
    if (raw === '52') return '#008CFF';
    if (raw === '53') return '#FF002B';
    if (raw === '54') return '#FFD000';
    // Rotterdam RET (OpenBlue Spectrum)
    if (isRet) {
        if (raw === 'A') return '#00FF66';
        if (raw === 'B') return '#FFD000';
        if (raw === 'C') return '#FF002B';
        if (raw === 'D') return '#008CFF';
        if (raw === 'E') return '#0044FF';
    }
    // Prague DPP (OpenBlue Spectrum)
    if (raw === 'A') return '#00FF66';
    if (raw === 'B') return '#FFD000';
    if (raw === 'C') return '#FF002B';
    return null;
}

function formatTripBadge(trip) {
    if (!trip) return { icon: 'directions_transit', label: t('trip_generic') };

    const rt = trip.routeType;
    const isRail = rt === 2 || (rt >= 100 && rt <= 199);
    const isMetro = rt === 1 || (rt >= 400 && rt <= 405);
    const isTram = rt === 0 || (rt >= 900 && rt <= 999);
    const isTrolley = rt === 11 || rt === 800;
    const isBus = rt === 3 || (rt >= 200 && rt <= 299) || (rt >= 700 && rt <= 799);

    let icon = 'directions_transit';
    let prefix = '';

    if (isTram) { icon = 'tram'; prefix = 'Tram '; }
    else if (isMetro) { icon = 'subway'; prefix = 'Metro '; }
    else if (isRail) { icon = 'train'; }
    else if (isTrolley) { icon = 'directions_bus'; prefix = t('trolleybus_prefix'); }
    else if (isBus) { icon = 'directions_bus'; prefix = 'Bus '; }

    let label = '';
    if (isRail) {
        const rsn = (trip.routeShortName || '').trim();
        const sn  = (trip.shortName || '').trim();
        if (rsn && sn) {
            const rsnLow = rsn.toLowerCase();
            const snLow  = sn.toLowerCase();
            if (snLow === rsnLow || snLow.startsWith(rsnLow + ' ')) {
                label = sn;
            } else if (rsnLow.startsWith(snLow + ' ')) {
                label = rsn;
            } else {
                const rParts = rsn.split(/\s+/);
                const sParts = sn.split(/\s+/);
                if (rParts.length > 1 && sParts.length > 1 && rParts[0].toLowerCase() === sParts[0].toLowerCase()) {
                    label = `${sn} ${rParts.slice(1).join(' ')}`;
                } else {
                    label = `${rsn} ${sn}`;
                }
            }
        } else {
            label = sn || rsn || trip.routeId || t('train_generic');
        }
    } else {
        const num = trip.routeShortName || trip.shortName || trip.routeId || '';
        label = num ? `${prefix}${num}` : t('trip_generic');
    }

    return { icon, label };
}

function parseTimeToMins(timeStr) {
    const m = /^(\d{2}):(\d{2})(?:\s*\(\+(\d+)d\))?$/.exec((timeStr || '').trim());
    if (!m) return null;
    return Number(m[1]) * 60 + Number(m[2]) + (m[3] ? Number(m[3]) * 1440 : 0);
}

function shiftTimeStr(timeStr, deltaMin) {
    const mins = parseTimeToMins(timeStr);
    if (mins === null) return timeStr;
    const total = Math.max(0, mins + deltaMin);
    const d = Math.floor(total / 1440);
    const rem = total % 1440;
    const hh = String(Math.floor(rem / 60)).padStart(2, '0');
    const mm = String(rem % 60).padStart(2, '0');
    return d > 0 ? `${hh}:${mm} (+${d}d)` : `${hh}:${mm}`;
}

function renderDelayPill(trip) {
    if (trip?.liveDelaySeconds === null || trip?.liveDelaySeconds === undefined) return '';
    const mins = Math.round(Number(trip.liveDelaySeconds) / 60);
    const stopHint = trip.liveDelayStopName ? t('delay_at_stop', { stop: trip.liveDelayStopName }) : '';
    if (mins >= 5) {
        return `<span class="delay-pill very-late" title="${escapeHtml(t('delay_current') + stopHint)}">+${mins} min</span>`;
    }
    if (mins >= 1) {
        return `<span class="delay-pill late" title="${escapeHtml(t('delay_current') + stopHint)}">+${mins} min</span>`;
    }
    if (mins <= -1) {
        return `<span class="delay-pill early" title="${escapeHtml(t('delay_early') + stopHint)}">${mins} min</span>`;
    }
    return `<span class="delay-pill ontime" title="${escapeHtml(t('delay_ontime_title') + stopHint)}">${escapeHtml(t('ontime'))}</span>`;
}

function getTransferWarning(legs, idx) {
    // Check if the transit leg before idx has a positive delay threatening the next transit leg
    let prevLeg = null;
    for (let i = idx - 1; i >= 0; i--) {
        if (!legs[i].isTransfer) { prevLeg = legs[i]; break; }
    }
    let nextLeg = null;
    for (let i = idx; i < legs.length; i++) {
        if (!legs[i].isTransfer) { nextLeg = legs[i]; break; }
    }
    if (!prevLeg || !nextLeg || prevLeg.trip?.liveDelaySeconds == null) return '';
    const delayMin = Math.round(Number(prevLeg.trip.liveDelaySeconds) / 60);
    if (delayMin <= 0) return '';

    const prevArr = parseTimeToMins(prevLeg.arrivalTime);
    const nextDep = parseTimeToMins(nextLeg.departureTime);
    if (prevArr === null || nextDep === null) return '';

    const walkMin = legs[idx].isTransfer ? (Number(legs[idx].durationMinutes) || 0) : 0;
    const effectiveBuffer = nextDep - (prevArr + delayMin);

    if (effectiveBuffer < walkMin) {
        return `<div class="transfer-warn danger"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-triangle_warning"></use></svg><span>${escapeHtml(t('warn_miss_transfer', { min: delayMin }))}</span></div>`;
    }
    if (effectiveBuffer <= walkMin + 2) {
        return `<div class="transfer-warn tight"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-triangle_warning"></use></svg><span>${escapeHtml(t('warn_tight_transfer', { min: delayMin, buf: effectiveBuffer }))}</span></div>`;
    }
    return '';
}

function renderResults(data) {
    if (!data.journeys || data.journeys.length === 0) {
        resultsList.innerHTML = '';
        earlierWrap.classList.add('hidden');
        laterWrap.classList.add('hidden');
        showError(t('err_no_connections', { origin: data.origin.name, target: data.target.name }));
        return;
    }

    resultsMeta.textContent = `${data.origin.name} → ${data.target.name} • ${data.queryMs} ms`;
    resultsMeta.classList.remove('hidden');
    earlierWrap.classList.remove('hidden');
    laterWrap.classList.remove('hidden');

    resultsList.innerHTML = data.journeys.map((j, idx) => {
        const fullFare = j.iredoTariff?.fares?.find(f => f.tariffName.toLowerCase().includes('plná') || f.tariffName.toLowerCase().includes('základní'))
            ?? j.iredoTariff?.fares?.[0];
        const pidFullFare = j.pidTariff?.fares?.[0];

        const legsHtml = j.legs.map((leg, legIdx) => {
            if (leg.isTransfer) {
                const sameStation = leg.departureStop.name === leg.arrivalStop.name;
                if (leg.isBike) {
                    const bi = leg.bikeInfo || {};
                    const kmTxt = bi.distanceMeters ? ` · ${(bi.distanceMeters / 1000).toFixed(1)} km` : '';
                    const availTxt = typeof bi.bikesAvailable === 'number'
                        ? (bi.bikesAvailable > 0 ? t('bikes_available', { count: bi.bikesAvailable }) : t('bikes_zero'))
                        : '';
                    const stationLine = bi.startStation
                        ? `<div class="bike-sub">${escapeHtml(bi.provider || 'Nextbike')}: ${escapeHtml(bi.startStation)}${availTxt ? ` (${escapeHtml(availTxt)})` : ''} → ${escapeHtml(bi.endStation || '')} • <strong>${escapeHtml(t('bikes_may_not_be_avail'))}</strong></div>`
                        : `<div class="bike-sub"><strong>${escapeHtml(t('bikes_may_not_be_avail'))}</strong></div>`;
                    return `
                        <div class="walk-row bike-row">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-bike"></use></svg>
                            <div class="bike-row-text">
                                <div>${escapeHtml(t('bike_leg_text', { min: leg.durationMinutes, km: kmTxt, from: leg.departureStop.name, to: leg.arrivalStop.name }))}</div>
                                ${stationLine}
                            </div>
                        </div>
                    `;
                }
                const isRun = Boolean(leg.isRunning);
                const walkLabel = sameStation
                    ? (isRun ? t('transfer_same_run', { min: leg.durationMinutes }) : t('transfer_same_walk', { min: leg.durationMinutes }))
                    : (isRun
                        ? t('transfer_run', { min: leg.durationMinutes, from: leg.departureStop.name, to: leg.arrivalStop.name })
                        : t('transfer_walk', { min: leg.durationMinutes, from: leg.departureStop.name, to: leg.arrivalStop.name }));
                const warnHtml = getTransferWarning(j.legs, legIdx);
                return `
                    <div class="walk-row${isRun ? ' run-row' : ''}">
                        ${ci(isRun ? 'directions_run' : 'directions_walk')}
                        <span>${escapeHtml(walkLabel)}</span>
                    </div>
                    ${warnHtml}
                `;
            }

            return renderTransitLegCardHtml(leg, {
                journeyIdx: idx,
                legIdx,
                country: selectedCountry
            });
        }).join('');

        const runBannerHtml = j.requiresRunning
            ? `<span class="meta-pill run-pill" title="${escapeHtml(t('run_pill_title'))}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-running"></use></svg>${escapeHtml(t('run_pill_label'))}</span>`
            : '';
        const bikeBannerHtml = j.requiresBike
            ? `<span class="meta-pill bike-pill" title="${escapeHtml(t('bike_pill_title'))}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-triangle_warning"></use></svg>${escapeHtml(t('bike_pill_label'))}</span>`
            : '';

        const delayWarnHtml = j.delayWarning ? `
            <div class="delay-transfer-banner">
                <div class="delay-transfer-banner-head">
                    <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-triangle_warning"></use></svg>
                    <span>${escapeHtml(j.delayWarning.message)}</span>
                </div>
                ${j.delayWarning.alternative ? `
                    <div class="delay-transfer-alt">
                        ${escapeHtml(t('next_possible_conn', { stop: j.delayWarning.transferStop }))} <strong>${escapeHtml(j.delayWarning.alternative.line)}</strong> (${j.delayWarning.alternative.departureTime} → ${j.delayWarning.alternative.arrivalTime})
                    </div>
                ` : ''}
            </div>
        ` : '';

        return `
            <article class="card journey-card${j.requiresRunning ? ' journey-card-run' : ''}${j.requiresBike ? ' journey-card-bike' : ''}" style="animation-delay: ${idx * 65}ms">
                <div class="journey-header">
                    <div class="journey-times">
                        <span class="time-main">${j.departureTime}</span>
                        <span class="time-arrow">→</span>
                        <span class="time-main">${j.arrivalTime}</span>
                    </div>
                    <div class="journey-summary">
                        ${bikeBannerHtml}
                        ${runBannerHtml}
                        <span class="meta-pill"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-clock"></use></svg>${formatDuration(j.durationMinutes)}</span>
                        <span class="meta-pill"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-repeat"></use></svg>${escapeHtml(formatTransfers(j.transfers))}</span>
                        <button type="button" class="map-btn" data-journey-idx="${idx}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-map"></use></svg><span>${escapeHtml(t('map_btn'))}</span></button>
                        <button type="button" class="add-to-trip-btn" data-journey-idx="${idx}" title="${escapeHtml(currentLang === 'en' ? 'Add to Trip Planner' : 'Přidat do plánovače cesty')}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-plus"></use></svg><span>${escapeHtml(currentLang === 'en' ? 'Plan' : 'Do cesty')}</span></button>
                        ${renderOrderedSystemPills(j)}
                    </div>
                </div>
                ${delayWarnHtml}
                <div class="legs-list">${legsHtml}</div>
                ${(j.iredoTariff || (j.iredoFromZone && j.iredoToZone) || j.pidTariff || j.idsJmkTariff || j.idolTariff || (j.idolFromZone && j.idolToZone) || j.cdTariff || j.regioJetTariff || j.regioJetQuery || j.flixBusTariff || j.mhdTrutnovTariff) ? `
                    <div class="card-pricing-footer">
                        <button type="button" class="btn-primary card-pricing-btn pricing-open-btn" data-journey-idx="${idx}">
                            <svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-banknote"></use></svg>
                            <span>${escapeHtml(t('show_fares'))}</span>
                        </button>
                    </div>
                ` : ''}
            </article>
        `;
    }).join('');

    wireResultInteractions(data);
    loadMissingTariffs(data);
}

function getOrderedTicketKeys(journey) {
    const fallbackOrder = ['iredo', 'mhd_trutnov', 'pid', 'jmk', 'idol', 'cd', 'rj', 'flix'];
    const legs = journey?.legs || [];
    const seen = new Map();
    const record = (key, idx) => {
        if (!seen.has(key)) seen.set(key, idx);
    };
    const parseZones = z => (z || '').split(',').map(s => s.trim()).filter(Boolean);
    const hasIredo = z => parseZones(z).some(t => /^I\d+$/.test(t));
    const hasIdol = z => parseZones(z).some(t => /^L\d+$/.test(t));
    const hasJmk = z => parseZones(z).some(t => /^B\d+$/.test(t));
    const hasPid = z => parseZones(z).some(t => /^(P|0|B|\d{1,2})$/.test(t));

    legs.forEach((leg, idx) => {
        if (leg.isTransfer) return;
        const agency = (leg.trip?.agencyName || '').toLowerCase();
        const rsn = (leg.trip?.routeShortName || '').toLowerCase();
        if (agency.includes('regiojet')) record('rj', idx);
        if (agency.includes('české dráhy')) record('cd', idx);
        if (agency.includes('flix') || rsn.includes('flix')) record('flix', idx);
        if (agency.includes('mhd trutnov')) record('mhd_trutnov', idx);

        const dz = leg.departureStop?.zoneId;
        const az = leg.arrivalStop?.zoneId;
        if (hasIredo(dz) && hasIredo(az)) record('iredo', idx);
        if (hasIdol(dz) && hasIdol(az)) record('idol', idx);
        if (hasJmk(dz) && hasJmk(az)) record('jmk', idx);
        if (hasPid(dz) && hasPid(az)) record('pid', idx);
    });

    legs.forEach((leg, idx) => {
        if (leg.isTransfer) return;
        const dz = leg.departureStop?.zoneId;
        const az = leg.arrivalStop?.zoneId;
        if (hasIredo(dz) || hasIredo(az)) record('iredo', idx);
        if (hasIdol(dz) || hasIdol(az)) record('idol', idx);
        if (hasJmk(dz) || hasJmk(az)) record('jmk', idx);
        if (hasPid(dz) || hasPid(az)) record('pid', idx);
    });

    return [...fallbackOrder].sort((a, b) => {
        const ia = seen.has(a) ? seen.get(a) : 999 + fallbackOrder.indexOf(a);
        const ib = seen.has(b) ? seen.get(b) : 999 + fallbackOrder.indexOf(b);
        return ia - ib;
    });
}

function renderOrderedSystemPills(j) {
    const pills = {
        iredo: (j.iredoTickets?.length > 1)
            ? `<span class="meta-pill system-pill">${j.iredoTickets.length}× IREDO</span>`
            : (j.iredoTariff || (j.iredoFromZone && j.iredoToZone)) ? `<span class="meta-pill system-pill">IREDO</span>` : '',
        mhd_trutnov: j.mhdTrutnovTariff
            ? `<span class="meta-pill mhd-trutnov-pill">MHD Trutnov ${formatPrice(j.mhdTrutnovTariff.cardPriceCzk)}</span>`
            : '',
        pid: j.pidTariff ? `<span class="meta-pill pid-price-pill">PID</span>` : '',
        jmk: j.idsJmkTariff ? `<span class="meta-pill idsjmk-pill">IDS JMK</span>` : '',
        idol: (j.idolTariff || (j.idolFromZone && j.idolToZone)) ? `<span class="meta-pill idol-pill">IDOL</span>` : '',
        cd: j.cdTariff ? `<span class="meta-pill cd-pill">ČD</span>` : '',
        rj: (j.regioJetTariff || j.regioJetQuery) ? `<span class="meta-pill rj-pill">RegioJet</span>` : '',
        flix: j.flixBusTariff
            ? (j.flixBusTariff.status === 'full'
                ? `<span class="meta-pill flix-pill flix-pill-full">FlixBus • ${escapeHtml(currentLang === 'en' ? 'Sold out' : 'Vyprodáno')}</span>`
                : `<span class="meta-pill flix-pill">FlixBus ${escapeHtml(j.flixBusTariff.displayPrice || '')}</span>`)
            : ''
    };
    return getOrderedTicketKeys(j).map(k => pills[k]).filter(Boolean).join('');
}

function getAgeProfile() {
    const val = ageSelect?.value || 'adult';
    switch (val) {
        case 'child6': return { key: 'child6', label: t('age_child6'), rjTariff: 'ATTENDED_CHILD', cdFactor: 0, cdLabel: t('cd_child6'), freeAll: true, halfDiscount: false };
        case 'child12': return { key: 'child12', label: t('age_child12'), rjTariff: 'CHILD_UNDER_12', cdFactor: 0.5, cdLabel: t('cd_child12'), freeAll: false, halfDiscount: true };
        case 'youth': return { key: 'youth', label: t('age_youth'), rjTariff: 'CZECH_STUDENT_PASS_15', cdFactor: 0.5, cdLabel: t('cd_youth'), freeAll: false, halfDiscount: true };
        case 'student': return { key: 'student', label: t('age_student'), rjTariff: 'CZECH_STUDENT_PASS_26', cdFactor: 0.5, cdLabel: t('cd_student'), freeAll: false, halfDiscount: true };
        case 'senior': return { key: 'senior', label: t('age_senior'), rjTariff: 'ISIC', cdFactor: 0.5, cdLabel: t('cd_senior'), freeAll: false, halfDiscount: true };
        default: return { key: 'adult', label: t('age_adult'), rjTariff: 'REGULAR', cdFactor: 1, cdLabel: t('cd_adult'), freeAll: false, halfDiscount: false };
    }
}

function formatFlixPrice(amount, currency) {
    const n = Number(amount);
    if (!Number.isFinite(n)) return '';
    if (currency === 'CZK') return `${Math.round(n)} Kč`;
    if (currency === 'EUR') return `${n.toFixed(2).replace('.', ',')} €`;
    if (currency === 'CHF') return `CHF ${n.toFixed(2)}`;
    if (currency === 'DKK') return `${Math.round(n)} kr`;
    return `${n.toFixed(2)} ${currency || ''}`.trim();
}

function renderPricingModalContent(journey) {
    const age = getAgeProfile();
    const irTickets = journey.iredoTickets?.length ? journey.iredoTickets : (journey.iredoTariff ? [journey.iredoTariff] : []);
    const pid = journey.pidTariff;
    const jmk = journey.idsJmkTariff;
    const idol = journey.idolTariff;
    const cd = journey.cdTariff;
    const flix = journey.flixBusTariff;
    const mhdTrutnov = journey.mhdTrutnovTariff;
    const rj = (journey.regioJetTariff && (!journey.regioJetTariffKey || journey.regioJetTariffKey === age.rjTariff))
        ? journey.regioJetTariff
        : null;

    function resolveIredoFare(ir) {
        const irBase = ir?.fares?.find(f => f.tariffName.toLowerCase().includes('plná') || f.tariffName.toLowerCase().includes('základní'))
            ?? ir?.fares?.[0];
        const irHalf = ir?.fares?.find(f => f.tariffName.toLowerCase().includes('50') || f.tariffName.toLowerCase().includes('zlevn'));
        if (!irBase) return null;
        if (age.freeAll) {
            return { tariffName: t('child_free'), validity: irBase.validity, cardPriceCzk: 0, cashPriceCzk: 0 };
        }
        if (age.halfDiscount) {
            return irHalf ?? {
                tariffName: t('discount_50', { age: age.label }),
                validity: irBase.validity,
                cardPriceCzk: Math.floor(Number(irBase.cardPriceCzk) * 0.5),
                cashPriceCzk: Math.floor(Number(irBase.cashPriceCzk) * 0.5)
            };
        }
        return irBase;
    }

    const resolvedIredoPairs = irTickets.map(ir => ({ ir, fare: resolveIredoFare(ir) })).filter(x => x.fare);

    const pidBase = pid?.fares?.[0];
    const pidHalf = pid?.fares?.find(f => f.tariffName.toLowerCase().includes('50') || f.tariffName.toLowerCase().includes('zvýhodn'));
    let pidFare = pidBase;
    if (pidBase && (age.freeAll || (pid.isPragueOnly && (age.key === 'child12' || age.key === 'senior')))) {
        pidFare = { tariffName: t('free_with_age', { age: age.label }), validity: pidBase.validity, appPriceCzk: 0, paperPriceCzk: 0 };
    } else if (pidBase && age.halfDiscount) {
        pidFare = pidHalf ?? {
            tariffName: t('reduced_50', { age: age.label }),
            validity: pidBase.validity,
            appPriceCzk: Math.floor(Number(pidBase.appPriceCzk) * 0.5),
            paperPriceCzk: Math.floor(Number(pidBase.paperPriceCzk) * 0.5)
        };
    }

    const jmkBase = jmk?.fares?.[0];
    let jmkFare = jmkBase;
    if (jmkBase && age.freeAll) {
        jmkFare = { tariffName: t('child_free'), validity: jmkBase.validity, priceCzk: 0 };
    } else if (jmkBase && age.halfDiscount) {
        jmkFare = {
            tariffName: t('discount_50', { age: age.label }),
            validity: jmkBase.validity,
            priceCzk: Math.floor(Number(jmkBase.priceCzk) / 2)
        };
    }

    let iredoCard = '';
    if (resolvedIredoPairs.length > 0) {
        const multi = resolvedIredoPairs.length > 1;
        const isAndroidBrowser = /android/i.test(navigator.userAgent || '');
        const iredoPlayUrl = 'https://play.google.com/store/apps/details?id=cz.oredo.iredo.app';
        const iredoOpenHref = isAndroidBrowser
            ? `intent://#Intent;package=cz.oredo.iredo.app;S.browser_fallback_url=${encodeURIComponent(iredoPlayUrl)};end`
            : iredoPlayUrl;
        iredoCard = resolvedIredoPairs.map(({ ir, fare }, idx) => `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill system-pill">${multi ? `IREDO (${idx + 1}/${resolvedIredoPairs.length})` : 'IREDO'}</span>
                    <span class="ticket-price">${formatPrice(fare.cardPriceCzk)} <span class="pricing-total-sub">${escapeHtml(t('card_app_iredo'))}</span> • ${formatPrice(fare.cashPriceCzk)} <span class="pricing-total-sub">${escapeHtml(t('cash'))}</span></span>
                </div>
                <div class="ticket-route">${escapeHtml(ir.fromZoneName)} → ${escapeHtml(ir.toZoneName)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(fare.tariffName)}</strong></span>
                    <span>${escapeHtml(t('validity_label'))} <strong>${escapeHtml(fare.validity)}</strong> ${escapeHtml(t('tariff_units', { units: ir.tariffUnits }))}</span>
                </div>
                <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:8px;align-items:center">
                    <a href="${iredoOpenHref}" ${isAndroidBrowser ? '' : 'target="_blank" rel="noopener noreferrer"'} class="btn-primary" style="display:inline-flex;align-items:center;gap:6px;padding:6px 12px;font-size:12px;text-decoration:none;border-radius:8px">
                        <span>${escapeHtml(currentLang === 'en' ? 'Open IREDO app' : 'Otevřít aplikaci IREDO')}</span>
                        <svg class="icon" aria-hidden="true" style="width:14px;height:14px"><use href="coolicons.svg#ci-chevron_right"></use></svg>
                    </a>
                </div>
                <details style="margin-top:8px;background:var(--surface-1);border:1px solid var(--border-color);border-radius:8px;padding:8px 10px;font-size:12px;color:var(--text-secondary)">
                    <summary style="cursor:pointer;font-weight:600;color:var(--text-primary)">${escapeHtml(currentLang === 'en' ? 'How to buy this ticket in the IREDO app' : 'Jak koupit jízdenku v aplikaci IREDO')}</summary>
                    <ol style="margin:6px 0 0 18px;padding:0;display:flex;flex-direction:column;gap:4px">
                        <li>${currentLang === 'en' ? 'Open the <strong>IREDO</strong> app and tap <strong>Tickets</strong> at the bottom.' : 'Otevři aplikaci <strong>IREDO</strong> a dole klepni na <strong>Jízdenky</strong>.'}</li>
                        <li>${currentLang === 'en' ? 'Tap <strong>Buy ticket</strong>.' : 'Zvol <strong>Koupit jízdenku</strong>.'}</li>
                        <li>${currentLang === 'en' ? `Enter origin and destination: <strong>${escapeHtml(ir.fromZoneName)} → ${escapeHtml(ir.toZoneName)}</strong>.` : `Jako počáteční a cílové místo zadej <strong>${escapeHtml(ir.fromZoneName)} → ${escapeHtml(ir.toZoneName)}</strong>.`}</li>
                        <li>${currentLang === 'en' ? `Choose tariff (<strong>${escapeHtml(fare.tariffName)}</strong>), pay, and activate the ticket before boarding.` : `Vyber tarif (<strong>${escapeHtml(fare.tariffName)}</strong>), zaplať a před nástupem jízdenku aktivuj.`}</li>
                    </ol>
                </details>
            </div>
        `).join('');
    } else if (journey.iredoFromZone && journey.iredoToZone) {
        iredoCard = renderTicketSkeletonCard('IREDO', `${journey.iredoFromZone} → ${journey.iredoToZone}`);
    }

    let mhdTrutnovCard = '';
    let mhdTrutnovCardP = 0;
    let mhdTrutnovCashP = 0;
    if (mhdTrutnov) {
        let mhdTariffLabel;
        if (age.freeAll) {
            mhdTrutnovCardP = 0;
            mhdTrutnovCashP = 0;
            mhdTariffLabel = t('child_free');
        } else if (age.key === 'child12') {
            mhdTrutnovCardP = Number(mhdTrutnov.childCardPriceCzk);
            mhdTrutnovCashP = Number(mhdTrutnov.childCashPriceCzk);
            mhdTariffLabel = currentLang === 'en' ? 'Child 6–15 (50%)' : 'Děti 6–15 let (50 %)';
        } else {
            mhdTrutnovCardP = Number(mhdTrutnov.cardPriceCzk);
            mhdTrutnovCashP = Number(mhdTrutnov.cashPriceCzk);
            mhdTariffLabel = age.key === 'senior'
                ? (currentLang === 'en' ? 'Standard 15+ (70+ free)' : 'Základní 15+ (senioři 70+ zdarma)')
                : (currentLang === 'en' ? 'Standard (15+)' : 'Základní (15+ let)');
        }
        const zoneShortCs = mhdTrutnov.zone === 1 ? 'I. pásmo' : 'II. pásmo';
        const zoneShortEn = mhdTrutnov.zone === 1 ? 'Zone I (I. pásmo)' : 'Zone II (II. pásmo)';
        const mhdGuide = currentLang === 'en'
            ? `<strong>How to buy on the bus:</strong> Select ${zoneShortEn} on the bus terminal and tap your bank card or IREDO card. Cash tickets are sold by the driver (${formatPrice(mhdTrutnovCashP)}).`
            : `<strong>Jak koupit v autobuse:</strong> Na terminálu v autobuse vyberte ${zoneShortCs} a přiložte platební kartu nebo IREDO kartu. Hotově koupíte jízdenku u řidiče (${formatPrice(mhdTrutnovCashP)}).`;
        mhdTrutnovCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill mhd-trutnov-pill">MHD Trutnov</span>
                    <span class="ticket-price">${formatPrice(mhdTrutnovCardP)} <span class="pricing-total-sub">${escapeHtml(currentLang === 'en' ? '(card / IREDO)' : '(karta / IREDO)')}</span> | ${formatPrice(mhdTrutnovCashP)} <span class="pricing-total-sub">${escapeHtml(t('cash'))}</span></span>
                </div>
                <div class="ticket-route">${escapeHtml(mhdTrutnov.zoneLabel || zoneShortCs)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(mhdTariffLabel)}</strong></span>
                    <span>${escapeHtml(t('validity_label'))} <strong>${escapeHtml(mhdTrutnov.validity)}</strong> (${mhdTrutnov.stopsCount} ${escapeHtml(currentLang === 'en' ? 'stops' : 'zast.')})</span>
                </div>
                <div style="margin-top:8px;padding:9px 11px;border-radius:8px;background:rgba(255,255,255,0.04);border:1px solid rgba(255,255,255,0.08);font-size:12px;color:var(--text-secondary);line-height:1.45;">
                    ${mhdGuide}
                </div>
            </div>
        `;
    }

    let pidCard = '';
    if (pid && pidFare) {
        const zoneLabel = pid.isPragueOnly ? t('prague_zone') : t('pid_zones_list', { zones: pid.zones.join(', ') });
        pidCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill pid-price-pill">PID</span>
                    <span class="ticket-price">${formatPrice(pidFare.appPriceCzk)} <span class="pricing-total-sub">(Lítačka)</span> • ${formatPrice(pidFare.paperPriceCzk)} <span class="pricing-total-sub">${escapeHtml(t('paper_ticket'))}</span></span>
                </div>
                <div class="ticket-route">${escapeHtml(zoneLabel)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(pidFare.tariffName)}</strong></span>
                    <span>${escapeHtml(t('validity_label'))} <strong>${escapeHtml(pidFare.validity)}</strong></span>
                </div>
            </div>
        `;
    }

    let jmkCard = '';
    if (jmk && jmkFare) {
        const zoneLabel = jmk.isBrnoOnly ? 'Brno (100, 101)' : t('jmk_zones_list', { zones: jmk.zones.join(', ') });
        jmkCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill idsjmk-pill">IDS JMK</span>
                    <span class="ticket-price">${formatPrice(jmkFare.priceCzk)}</span>
                </div>
                <div class="ticket-route">${escapeHtml(zoneLabel)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(jmkFare.tariffName)}</strong></span>
                    <span>${escapeHtml(t('validity_label'))} <strong>${escapeHtml(jmkFare.validity)}</strong></span>
                </div>
            </div>
        `;
    }

    let idolFare = idol;
    if (idol && age.freeAll) {
        idolFare = { ...idol, tariffName: t('child_free'), cardPriceCzk: 0, cashPriceCzk: 0 };
    } else if (idol && age.halfDiscount) {
        idolFare = {
            ...idol,
            tariffName: t('discount_50', { age: age.label }),
            cardPriceCzk: Math.round(Number(idol.cardPriceCzk) * 0.5),
            cashPriceCzk: Math.round(Number(idol.cashPriceCzk) * 0.5)
        };
    }

    let idolCard = '';
    if (idolFare) {
        idolCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill idol-pill">IDOL</span>
                    <span class="ticket-price">${formatPrice(idolFare.cardPriceCzk)} <span class="pricing-total-sub">(Opuscard / Idolka)</span> • ${formatPrice(idolFare.cashPriceCzk)} <span class="pricing-total-sub">${escapeHtml(t('cash'))}</span></span>
                </div>
                <div class="ticket-route">${escapeHtml(idolFare.fromZoneName)} → ${escapeHtml(idolFare.toZoneName)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(idolFare.tariffName)}</strong></span>
                    <span>${escapeHtml(t('validity_label'))} <strong>${escapeHtml(idolFare.validity)}</strong> ${escapeHtml(t('tariff_units', { units: idolFare.tariffUnits }))}</span>
                </div>
            </div>
        `;
    } else if (journey.idolFromZone && journey.idolToZone) {
        idolCard = `<div class="ticket-card"><span class="tariff-loading">${escapeHtml(t('loading_idol_ticket', { from: journey.idolFromZone, to: journey.idolToZone }))}</span></div>`;
    }

    let cdCard = '';
    let cdPrice = 0;
    if (cd) {
        const cdClass = journey.selectedCdClass || '2';
        const classMult = cdClass === '1' ? 1.5 : 1;
        cdPrice = Math.round(Number(cd.flexiPriceCzk) * classMult * age.cdFactor);
        const cdIn25 = age.freeAll ? 0 : Math.round(Number(cd.in25PriceCzk) * classMult * (age.halfDiscount ? age.cdFactor : 1));
        const priceRight = age.key === 'adult'
            ? `${formatPrice(cdPrice)} <span class="pricing-total-sub">(IN 25: ${formatPrice(cdIn25)})</span>`
            : formatPrice(cdPrice);
        cdCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill cd-pill">České dráhy</span>
                    <span class="ticket-price">${priceRight}</span>
                </div>
                <div class="ticket-route">${escapeHtml(cd.fromStation)} → ${escapeHtml(cd.toStation)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(age.cdLabel)}</strong> (${cd.distanceKm} km)</span>
                    <span>${escapeHtml(t('validity_label'))} <strong>${escapeHtml(cd.validity)}</strong></span>
                </div>
                <div style="font-size:11.5px;color:var(--text-tertiary);margin-top:4px">
                    ${currentLang === 'en'
                        ? 'Flexi basic fare • Train-bound tickets on cd.cz / Můj vlak are often cheaper.'
                        : 'Flexi základní tarif • Vázaná jízdenka na cd.cz / v Můj vlak bývá levnější.'}
                </div>
                <div class="ticket-class-row">
                    <label for="cd-class-select">${escapeHtml(t('class_label'))}</label>
                    <select id="cd-class-select" class="ticket-class-select" data-ticket="cd">
                        <option value="2"${cdClass === '2' ? ' selected' : ''}>${escapeHtml(t('class_2'))}</option>
                        <option value="1"${cdClass === '1' ? ' selected' : ''}>${escapeHtml(t('class_1'))}</option>
                    </select>
                </div>
                ${(() => {
                    const isAndroid = /android/i.test(navigator.userAgent || '');
                    const cdWebUrl = currentLang === 'en' ? 'https://www.cd.cz/en/spojeni-a-jizdenka/' : 'https://www.cd.cz/spojeni-a-jizdenka/';
                    const cdHref = isAndroid
                        ? `intent://#Intent;package=cz.cd.mujvlak;S.browser_fallback_url=${encodeURIComponent(cdWebUrl)};end`
                        : cdWebUrl;
                    const cdBtnLabel = isAndroid
                        ? (currentLang === 'en' ? 'Buy in Můj vlak / cd.cz' : 'Koupit v Můj vlak / cd.cz')
                        : (currentLang === 'en' ? 'Buy ticket on cd.cz' : 'Koupit jízdenku na cd.cz');
                    return `
                        <div style="margin-top:8px">
                            <a href="${cdHref}" ${isAndroid ? '' : 'target="_blank" rel="noopener noreferrer"'} class="btn-primary" style="display:inline-flex;align-items:center;gap:6px;padding:6px 12px;font-size:12px;text-decoration:none;border-radius:8px;background:#008cff;border-color:#008cff;color:#ffffff">
                                <span>${escapeHtml(cdBtnLabel)}</span>
                                <svg class="icon" aria-hidden="true" style="width:14px;height:14px"><use href="coolicons.svg#ci-chevron_right"></use></svg>
                            </a>
                        </div>
                    `;
                })()}
            </div>
        `;
    }

    let rjCard = '';
    let rjPrice = 0;
    if (rj) {
        const classes = Array.isArray(rj.classes) && rj.classes.length ? rj.classes : [];
        const selectedRjKey = (journey.selectedRjClass && classes.some(c => c.key === journey.selectedRjClass))
            ? journey.selectedRjClass
            : (classes[0]?.key || '');
        const chosenRjClass = classes.find(c => c.key === selectedRjKey) || null;
        rjPrice = chosenRjClass ? Number(chosenRjClass.priceCzk) : Number(rj.priceFromCzk);

        const priceStr = chosenRjClass
            ? formatPrice(rjPrice)
            : (rj.priceToCzk > rj.priceFromCzk
                ? `${escapeHtml(t('price_from', { from: formatPrice(rj.priceFromCzk) }))} <span class="pricing-total-sub">${escapeHtml(t('price_to', { to: formatPrice(rj.priceToCzk) }))}</span>`
                : formatPrice(rj.priceFromCzk));

        const classSelectHtml = classes.length ? `
            <div class="ticket-class-row">
                <label for="rj-class-select">${escapeHtml(t('class_label'))}</label>
                <select id="rj-class-select" class="ticket-class-select" data-ticket="rj">
                    ${classes.map(c => `<option value="${escapeHtml(c.key)}"${c.key === selectedRjKey ? ' selected' : ''}>${escapeHtml(c.name)} (${formatPrice(c.priceCzk)})</option>`).join('')}
                </select>
            </div>
        ` : '';

        rjCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill rj-pill">RegioJet</span>
                    <span class="ticket-price">${priceStr}</span>
                </div>
                <div class="ticket-route">${escapeHtml(rj.fromStation)} → ${escapeHtml(rj.toStation)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(age.label)}</strong></span>
                    <span>${escapeHtml(t('connection_label'))} <strong>${escapeHtml(rj.departureTime)} → ${escapeHtml(rj.arrivalTime)}</strong></span>
                </div>
                ${classSelectHtml}
                ${(() => {
                    const isAndroid = /android/i.test(navigator.userAgent || '');
                    const rjWebUrl = rj.bookingUrl || 'https://regiojet.cz/';
                    const rjHref = isAndroid
                        ? `intent://#Intent;package=cz.studentagency.regiojet;S.browser_fallback_url=${encodeURIComponent(rjWebUrl)};end`
                        : rjWebUrl;
                    const rjBtnLabel = isAndroid
                        ? (currentLang === 'en' ? 'Buy in RegioJet / regiojet.cz' : 'Koupit v RegioJet / regiojet.cz')
                        : (currentLang === 'en' ? 'Buy ticket on regiojet.cz' : 'Koupit jízdenku na regiojet.cz');
                    return `
                        <div style="margin-top:8px">
                            <a href="${escapeHtml(rjHref)}" ${isAndroid ? '' : 'target="_blank" rel="noopener noreferrer"'} class="btn-primary" style="display:inline-flex;align-items:center;gap:6px;padding:6px 12px;font-size:12px;text-decoration:none;border-radius:8px;background:#ffd000;border-color:#ffd000;color:#101012;font-weight:700">
                                <span>${escapeHtml(rjBtnLabel)}</span>
                                <svg class="icon" aria-hidden="true" style="width:14px;height:14px"><use href="coolicons.svg#ci-chevron_right"></use></svg>
                            </a>
                        </div>
                    `;
                })()}
            </div>
        `;
    } else if (journey.regioJetQuery) {
        rjCard = `<div class="ticket-card"><span class="tariff-loading">${escapeHtml(t('loading_rj_ticket', { from: journey.regioJetQuery.fromName, to: journey.regioJetQuery.toName }))}</span></div>`;
    }

    let flixCard = '';
    if (flix) {
        const isFull = flix.status === 'full';
        const priceRight = isFull
            ? `<span style="color:var(--ob-red);font-weight:700">${escapeHtml(currentLang === 'en' ? 'Sold out' : 'Vyprodáno')}</span>`
            : `${escapeHtml(flix.displayPrice)}${flix.priceWithFee > flix.price ? ` <span class="pricing-total-sub">(${escapeHtml(currentLang === 'en' ? 'incl. service fee' : 'vč. poplatku')}: ${escapeHtml(formatFlixPrice(flix.priceWithFee, flix.currency))})</span>` : ''}`;
        flixCard = `
            <div class="ticket-card">
                <div class="ticket-card-top">
                    <span class="meta-pill ${isFull ? 'flix-pill-full' : 'flix-pill'}">FlixBus</span>
                    <span class="ticket-price">${priceRight}</span>
                </div>
                <div class="ticket-route">${escapeHtml(flix.fromCity)} → ${escapeHtml(flix.toCity)}</div>
                <div class="ticket-meta">
                    <span>${escapeHtml(t('tariff_label'))} <strong>${escapeHtml(currentLang === 'en' ? 'Dynamic live fare (1 adult)' : 'Dynamická živá cena (1 dospělý)')}</strong></span>
                    <span>${escapeHtml(t('connection_label'))} <strong>${escapeHtml(flix.departureTime)} → ${escapeHtml(flix.arrivalTime)}</strong></span>
                </div>
                ${(() => {
                    const isAndroid = /android/i.test(navigator.userAgent || '');
                    const flixWebUrl = flix.bookingUrl || 'https://www.flixbus.cz/';
                    const flixHref = isAndroid
                        ? `intent://#Intent;package=de.flixbus.app;S.browser_fallback_url=${encodeURIComponent(flixWebUrl)};end`
                        : flixWebUrl;
                    const flixBtnLabel = isAndroid
                        ? (currentLang === 'en' ? 'Buy in FlixBus / flixbus.cz' : 'Koupit v FlixBus / flixbus.cz')
                        : (currentLang === 'en' ? 'Buy ticket on flixbus.cz' : 'Koupit jízdenku na flixbus.cz');
                    return `
                        <div class="ticket-class-row" style="margin-top:8px">
                            <a href="${escapeHtml(flixHref)}" ${isAndroid ? '' : 'target="_blank" rel="noopener noreferrer"'} class="btn-primary" style="display:inline-flex;align-items:center;gap:6px;padding:6px 12px;font-size:12px;text-decoration:none;border-radius:8px;background:#00ff66;border-color:#00ff66;color:#101012;font-weight:700">
                                <span>${escapeHtml(flixBtnLabel)}</span>
                                <svg class="icon" aria-hidden="true" style="width:14px;height:14px"><use href="coolicons.svg#ci-chevron_right"></use></svg>
                            </a>
                        </div>
                    `;
                })()}
            </div>
        `;
    }

    let totalCard = 0;
    let totalCash = 0;
    for (const { fare } of resolvedIredoPairs) {
        totalCard += Number(fare.cardPriceCzk);
        totalCash += Number(fare.cashPriceCzk);
    }
    if (pidFare) { totalCard += Number(pidFare.appPriceCzk); totalCash += Number(pidFare.paperPriceCzk); }
    if (jmkFare) { totalCard += Number(jmkFare.priceCzk); totalCash += Number(jmkFare.priceCzk); }
    if (idolFare) { totalCard += Number(idolFare.cardPriceCzk); totalCash += Number(idolFare.cashPriceCzk); }
    if (cd) { totalCard += cdPrice; totalCash += cdPrice; }
    if (rj) { totalCard += rjPrice; totalCash += rjPrice; }
    if (mhdTrutnov) { totalCard += mhdTrutnovCardP; totalCash += mhdTrutnovCashP; }
    if (flix && flix.status !== 'full' && flix.currency === 'CZK') {
        totalCard += Number(flix.price);
        totalCash += Number(flix.price);
    }

    const summaryHtml = (resolvedIredoPairs.length > 0 || mhdTrutnov || pidFare || jmkFare || idolFare || cd || rj || (flix && flix.status !== 'full' && flix.currency === 'CZK')) ? `
        <div class="pricing-summary-card">
            <div class="pricing-summary-row">
                <span class="pricing-total-label">${escapeHtml(t('trip_total'))}</span>
                <span class="pricing-total-values">${formatPrice(totalCard)} <span class="pricing-total-sub">${escapeHtml(t('card_app_total'))}</span> • ${formatPrice(totalCash)} <span class="pricing-total-sub">${escapeHtml(t('cash_paper_total'))}</span></span>
            </div>
            ${journey.iredoSplitStop ? `<div class="pricing-total-label">${t('iredo_split_info', { count: resolvedIredoPairs.length, stop: escapeHtml(journey.iredoSplitStop) })}</div>` : ''}
            ${journey.tariffSplitStop ? `<div class="pricing-total-label">${t('tariff_split_info', { stop: escapeHtml(journey.tariffSplitStop) })}</div>` : ''}
        </div>
    ` : '';

    const cardsByKey = {
        iredo: iredoCard,
        mhd_trutnov: mhdTrutnovCard,
        pid: pidCard,
        jmk: jmkCard,
        idol: idolCard,
        cd: cdCard,
        rj: rjCard,
        flix: flixCard
    };
    const orderedCardsHtml = getOrderedTicketKeys(journey).map(k => cardsByKey[k]).filter(Boolean).join('');

    pricingModalBody.innerHTML = orderedCardsHtml + summaryHtml;
}

let activePricingJourney = null;
let activePricingData = null;

pricingModalBody.addEventListener('change', e => {
    const sel = e.target.closest('.ticket-class-select');
    if (!sel || !activePricingJourney) return;
    if (sel.dataset.ticket === 'cd') activePricingJourney.selectedCdClass = sel.value;
    if (sel.dataset.ticket === 'rj') activePricingJourney.selectedRjClass = sel.value;
    renderPricingModalContent(activePricingJourney);
});

async function openPricingModal(data, journey) {
    activePricingData = data;
    activePricingJourney = journey;
    const age = getAgeProfile();
    pricingModalTitle.textContent = t('fares_modal_title', { origin: data.origin.name, target: data.target.name });
    pricingModalSubtitle.textContent = `${journey.departureTime} – ${journey.arrivalTime} (${formatDuration(journey.durationMinutes)}) • ${age.label}`;
    renderPricingModalContent(journey);
    pricingModal.classList.remove('hidden');

    const fetches = [];
    if (!journey.iredoTariff && journey.iredoFromZone && journey.iredoToZone) {
        const irUrl = buildIredoTariffUrl(journey);
        fetches.push(fetch(irUrl)
            .then(r => r.ok ? r.json() : null)
            .then(t => { if (t) applyIredoTariffResponse(journey, t); })
            .catch(() => {}));
    }
    if (!journey.idolTariff && journey.idolFromZone && journey.idolToZone) {
        fetches.push(fetch(`/api/idol-tariff?fromZone=${encodeURIComponent(journey.idolFromZone)}&toZone=${encodeURIComponent(journey.idolToZone)}`)
            .then(r => r.ok ? r.json() : null)
            .then(t => { if (t) journey.idolTariff = t; })
            .catch(() => {}));
    }
    if ((!journey.regioJetTariff || journey.regioJetTariffKey !== age.rjTariff) && journey.regioJetQuery) {
        const q = journey.regioJetQuery;
        fetches.push(fetch(`/api/regiojet-tariff?from=${q.fromStopIndex}&to=${q.toStopIndex}&date=${encodeURIComponent(q.date)}&time=${encodeURIComponent(q.time)}&tariff=${encodeURIComponent(age.rjTariff)}`)
            .then(r => r.ok ? r.json() : null)
            .then(t => {
                if (t) {
                    journey.regioJetTariff = t;
                    journey.regioJetTariffKey = age.rjTariff;
                }
            })
            .catch(() => {}));
    }
    if (fetches.length) {
        await Promise.all(fetches);
        renderPricingModalContent(journey);
    }
}

function closePricingModal() {
    pricingModal.classList.add('hidden');
}

pricingBackdrop.addEventListener('click', closePricingModal);
pricingCloseBtn.addEventListener('click', closePricingModal);

function renderTicketSkeletonCard(systemLabel, routeHint) {
    return `
        <div class="ticket-card ticket-skeleton-card">
            <div class="ticket-card-top">
                <span class="meta-pill system-pill">${escapeHtml(systemLabel)}</span>
                <span class="skel-bar skel-price"></span>
            </div>
            <div class="skel-bar skel-route"></div>
            <div class="ticket-meta">
                <span class="skel-bar skel-meta"></span>
                <span class="tariff-loading">${escapeHtml(t('loading_fare', { hint: routeHint }))}</span>
            </div>
        </div>
    `;
}

function buildIredoTariffUrl(j) {
    const p = new URLSearchParams({ fromZone: j.iredoFromZone, toZone: j.iredoToZone });
    if (j.iredoVisitedZones) p.set('visitedZones', j.iredoVisitedZones);
    if (j.iredoDurationMinutes) p.set('durationMin', String(j.iredoDurationMinutes));
    return `/api/iredo-tariff?${p}`;
}

function applyIredoTariffResponse(journey, t) {
    journey.iredoTariff = t;
    if (Array.isArray(t.tickets) && t.tickets.length > 0) {
        journey.iredoTickets = t.tickets;
    }
    if (t.splitStop) {
        journey.iredoSplitStop = t.splitStop;
    }
}

async function loadMissingTariffs(data) {
    const pendingIredo = new Map();
    const pendingIdol = new Map();
    const pendingRj = new Map();
    data.journeys.forEach((j, idx) => {
        if (!j.iredoTariff && j.iredoFromZone && j.iredoToZone) {
            const key = `${j.iredoFromZone}:${j.iredoToZone}:${j.iredoVisitedZones || ''}:${j.iredoDurationMinutes || 0}`;
            if (!pendingIredo.has(key)) pendingIredo.set(key, []);
            pendingIredo.get(key).push({ idx, j });
        }
        if (!j.idolTariff && j.idolFromZone && j.idolToZone) {
            const key = `${j.idolFromZone}:${j.idolToZone}`;
            if (!pendingIdol.has(key)) pendingIdol.set(key, []);
            pendingIdol.get(key).push({ idx, from: j.idolFromZone, to: j.idolToZone });
        }
        if (!j.regioJetTariff && j.regioJetQuery) {
            const q = j.regioJetQuery;
            const key = `${q.fromStopIndex}:${q.toStopIndex}:${q.date}:${q.time}`;
            if (!pendingRj.has(key)) pendingRj.set(key, []);
            pendingRj.get(key).push({ idx, q });
        }
    });

    await Promise.all([
        ...[...pendingIredo.values()].map(async group => {
            const { j } = group[0];
            try {
                const res = await fetch(buildIredoTariffUrl(j));
                if (!res.ok) return;
                const tariff = await res.json();
                for (const { idx } of group) {
                    if (data.journeys?.[idx]) {
                        applyIredoTariffResponse(data.journeys[idx], tariff);
                        if (activePricingJourney === data.journeys[idx] && !pricingModal.classList.contains('hidden')) {
                            renderPricingModalContent(activePricingJourney);
                        }
                    }
                }
            } catch { /* ignore */ }
        }),
        ...[...pendingIdol.values()].map(async group => {
            const { from, to } = group[0];
            try {
                const res = await fetch(`/api/idol-tariff?fromZone=${encodeURIComponent(from)}&toZone=${encodeURIComponent(to)}`);
                if (!res.ok) return;
                const tariff = await res.json();
                for (const { idx } of group) {
                    if (data.journeys?.[idx]) data.journeys[idx].idolTariff = tariff;
                }
            } catch { /* ignore */ }
        }),
        ...[...pendingRj.values()].map(async group => {
            const { q } = group[0];
            const age = getAgeProfile();
            try {
                const res = await fetch(`/api/regiojet-tariff?from=${q.fromStopIndex}&to=${q.toStopIndex}&date=${encodeURIComponent(q.date)}&time=${encodeURIComponent(q.time)}&tariff=${encodeURIComponent(age.rjTariff)}`);
                if (!res.ok) return;
                const tariff = await res.json();
                for (const { idx } of group) {
                    if (data.journeys?.[idx]) {
                        data.journeys[idx].regioJetTariff = tariff;
                        data.journeys[idx].regioJetTariffKey = age.rjTariff;
                    }
                }
            } catch { /* ignore */ }
        })
    ]);
}

function wireResultInteractions(data) {
    resultsList.querySelectorAll('.map-btn:not(.pricing-open-btn)').forEach(btn => {
        btn.addEventListener('click', () => {
            const j = data.journeys[Number(btn.dataset.journeyIdx)];
            if (j) openJourneyMap(data, j);
        });
    });

    resultsList.querySelectorAll('.add-to-trip-btn').forEach(btn => {
        btn.addEventListener('click', () => {
            const j = data.journeys[Number(btn.dataset.journeyIdx)];
            if (j && window.OpenTransitPlanner) {
                window.OpenTransitPlanner.addJourney(j, data.baseDateStr, selectedCountry);
                btn.classList.add('added');
                const span = btn.querySelector('span');
                if (span) span.textContent = currentLang === 'en' ? 'Added' : 'Přidáno';
                setTimeout(() => {
                    btn.classList.remove('added');
                    if (span) span.textContent = currentLang === 'en' ? 'Plan' : 'Do cesty';
                }, 1600);
            }
        });
    });

    resultsList.querySelectorAll('.pricing-open-btn').forEach(btn => {
        btn.addEventListener('click', () => {
            const j = data.journeys[Number(btn.dataset.journeyIdx)];
            if (j) openPricingModal(data, j);
        });
    });

    wireLegCardInteractions(resultsList, (jIdx, lIdx) => data.journeys?.[jIdx]?.legs?.[lIdx]);
}

function renderTransitLegCardHtml(leg, opts = {}) {
    const idx = opts.journeyIdx ?? 0;
    const legIdx = opts.legIdx ?? 0;
    const cc = (opts.country || selectedCountry || 'cz').toLowerCase();
    const extraLeftHtml = opts.extraLeftHtml || '';
    const extraRightHtml = opts.extraRightHtml || '';

    const badge = formatTripBadge(leg.trip);
    const metroColor = getPragueMetroColor(leg.trip);
    const legStyleAttr = metroColor ? ` style="--leg-accent:${metroColor};--leg-arrival-dot:${metroColor}"` : '';
    const headsign = leg.trip?.headsign ? escapeHtml(t('towards', { headsign: leg.trip.headsign })) : '';
    const agency = leg.trip?.agencyName ? `<span class="leg-agency">${escapeHtml(leg.trip.agencyName)}</span>` : '';
    const infoTitle = escapeHtml(t('trip_info_title'));
    const infoBtn = `<button type="button" class="leg-info-btn" data-journey-idx="${idx}" data-leg-idx="${legIdx}" title="${infoTitle}" aria-label="${infoTitle}"><svg class="icon icon-outlined" aria-hidden="true"><use href="coolicons.svg#ci-circle_info"></use></svg></button>`;
    const disruptionPill = (leg.trip?.disruptions?.length > 0)
        ? `<button type="button" class="leg-disruption-pill" data-journey-idx="${idx}" data-leg-idx="${legIdx}" title="${escapeHtml(leg.trip.disruptions[0].title)}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-triangle_warning"></use></svg><span>${escapeHtml(t('disruption_count', { count: leg.trip.disruptions.length }))}</span></button>`
        : '';
    const delayPill = renderDelayPill(leg.trip);
    const delayMin = leg.trip?.liveDelaySeconds != null ? Math.round(Number(leg.trip.liveDelaySeconds) / 60) : 0;
    const depTimeHtml = delayMin > 0
        ? `${leg.departureTime}<span class="time-delayed">${shiftTimeStr(leg.departureTime, delayMin)}</span>`
        : leg.departureTime;
    const arrTimeHtml = delayMin > 0
        ? `${leg.arrivalTime}<span class="time-delayed">${shiftTimeStr(leg.arrivalTime, delayMin)}</span>`
        : leg.arrivalTime;
    const tripId = leg.trip?.tripId;
    const connCode = tripId !== undefined ? `OT-${cc.toUpperCase()}-${tripId}` : '';

    return `
        <div class="leg-card"${legStyleAttr}>
            <div class="leg-card-header">
                <div class="leg-card-title">
                    ${extraLeftHtml}
                    ${ci(badge.icon)}
                    <span class="line-badge">${escapeHtml(badge.label)}</span>
                    ${delayPill}
                    ${disruptionPill}
                    <span class="leg-headsign">${headsign}</span>
                    ${infoBtn}
                </div>
                <div class="leg-card-right">
                    ${agency}
                    <span class="leg-duration">${formatDuration(leg.durationMinutes)}</span>
                    ${tripId !== undefined ? `<button type="button" class="leg-expand-btn" data-trip-id="${tripId}" data-country="${escapeHtml(cc)}" data-dep-idx="${leg.departureStop?.index ?? 0}" data-arr-idx="${leg.arrivalStop?.index ?? 0}" data-journey-idx="${idx}" data-leg-idx="${legIdx}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-chevron_down"></use></svg><span>${escapeHtml(t('stops_btn'))}</span></button>` : ''}
                    ${extraRightHtml}
                </div>
            </div>
            ${tripId !== undefined ? `<div class="leg-reports-strip hidden" data-trip-id="${tripId}" data-country="${escapeHtml(cc)}"></div>` : ''}
            <div class="leg-endpoints">
                <div class="leg-stop-row">
                    <span class="leg-stop-time">${depTimeHtml}</span>
                    <span class="leg-dot"></span>
                    <span class="leg-stop-name">
                        <span class="stop-name-with-flag">${escapeHtml(leg.departureStop?.name || '')}${renderForeignFlag(leg.departureStop)}</span>
                        ${renderStopMeta(leg.departureStop || {})}
                    </span>
                </div>
                <div class="leg-stop-row arrival">
                    <span class="leg-stop-time">${arrTimeHtml}</span>
                    <span class="leg-dot"></span>
                    <span class="leg-stop-name">
                        <span class="stop-name-with-flag">${escapeHtml(leg.arrivalStop?.name || '')}${renderForeignFlag(leg.arrivalStop)}</span>
                        ${renderStopMeta(leg.arrivalStop || {})}
                    </span>
                </div>
            </div>
            <div class="leg-full-stops-wrap accordion">
                <div class="accordion-inner">
                    <div class="leg-full-stops"></div>
                    <div class="leg-composition-wrap hidden"></div>
                    <div class="leg-service-info hidden"></div>
                    ${connCode ? `
                    <div class="leg-code-footer">
                        <button type="button" class="leg-copy-code-btn" data-code="${escapeHtml(connCode)}">
                            ${ci('layers', 'leg-copy-code-icon')}
                            <span class="leg-copy-code-label">${escapeHtml(t('copy_connection_code'))}</span>
                            <code class="leg-copy-code-val">${escapeHtml(connCode)}</code>
                        </button>
                    </div>` : ''}
                </div>
            </div>
        </div>
    `;
}

function wireLegCardInteractions(container, getLegFn) {
    if (!container) return;

    loadBatchReportsForContainer(container);

    container.querySelectorAll('.leg-info-btn, .leg-disruption-pill').forEach(btn => {
        btn.addEventListener('click', () => {
            const leg = getLegFn(Number(btn.dataset.journeyIdx), Number(btn.dataset.legIdx));
            if (leg?.trip) openTripInfoModal(leg.trip);
        });
    });

    container.querySelectorAll('.leg-expand-btn').forEach(btn => {
        btn.addEventListener('click', async () => {
            const card = btn.closest('.leg-card');
            const wrap = card.querySelector('.leg-full-stops-wrap');
            const fullStops = card.querySelector('.leg-full-stops');
            const compWrap = card.querySelector('.leg-composition-wrap');
            const serviceWrap = card.querySelector('.leg-service-info');

            if (wrap.classList.contains('open')) {
                wrap.classList.remove('open');
                btn.classList.remove('expanded');
                return;
            }

            const tripId = btn.dataset.tripId;
            const legCountry = (btn.dataset.country || selectedCountry || 'cz').toLowerCase();
            const depIdx = Number(btn.dataset.depIdx);
            const arrIdx = Number(btn.dataset.arrIdx);
            const leg = getLegFn(Number(btn.dataset.journeyIdx), Number(btn.dataset.legIdx));
            const trip = leg?.trip || { tripId: Number(tripId) };

            const cacheKey = `${legCountry}:${tripId}`;
            const cachedInfo = tripInfoCache.get(cacheKey);
            const isRail = trip.routeType === 2 || (trip.routeType >= 100 && trip.routeType <= 199) || trip.routeType === 1 || (trip.routeType >= 400 && trip.routeType <= 405);

            const infoPromise = cachedInfo
                ? Promise.resolve(cachedInfo)
                : (legCountry === selectedCountry
                    ? fetchTripInfo(tripId)
                    : fetch(`/api/trip-info?tripId=${encodeURIComponent(tripId)}&country=${encodeURIComponent(legCountry)}`).then(r => r.ok ? r.json() : null).catch(() => null));

            if (!fullStops.dataset.loaded) {
                btn.disabled = true;
                try {
                    const stopsKey = `${legCountry}:${tripId}`;
                    let tripData = tripStopsCache.get(stopsKey) || (legCountry === selectedCountry ? tripStopsCache.get(tripId) : null);
                    if (!tripData) {
                        const res = await fetch(`/api/trips/${tripId}/stops?country=${encodeURIComponent(legCountry)}`);
                        if (!res.ok) return;
                        tripData = await res.json();
                        tripStopsCache.set(stopsKey, tripData);
                    }

                    const startPos = tripData.stops.findIndex(s => s.index === depIdx);
                    const endPos = tripData.stops.findIndex((s, i) => i >= Math.max(0, startPos) && s.index === arrIdx);

                    fullStops.innerHTML = tripData.stops.map((s, i) => {
                        let cls = 'leg-stop-row';
                        if (startPos !== -1 && endPos !== -1) {
                            if (i < startPos || i > endPos) cls += ' dimmed';
                            else if (i > startPos && i < endPos) cls += ' intermediate';
                            else if (i === endPos) cls += ' arrival';
                        }
                        const sf = Number(s.stopFlags || 0);
                        const flagBadges = [
                            (sf & 1) ? `<svg class="icon stop-flag-icon" title="${escapeHtml(t('flag_request_stop'))}" aria-hidden="true"><use href="coolicons.svg#ci-close"></use></svg>` : '',
                            (sf & 2) ? `<svg class="icon stop-flag-icon warn" title="${escapeHtml(t('flag_on_demand'))}" aria-hidden="true"><use href="coolicons.svg#ci-phone_call"></use></svg>` : '',
                            (sf & 4) ? `<svg class="icon stop-flag-icon warn" title="${escapeHtml(t('flag_boarding_only'))}" aria-hidden="true"><use href="coolicons.svg#ci-log_in"></use></svg>` : '',
                            (sf & 8) ? `<svg class="icon stop-flag-icon warn" title="${escapeHtml(t('flag_alighting_only'))}" aria-hidden="true"><use href="coolicons.svg#ci-log_out"></use></svg>` : ''
                        ].join('');
                        return `
                            <div class="${cls}">
                                <span class="leg-stop-time">${s.time}</span>
                                <span class="leg-dot"></span>
                                <span class="leg-stop-name">
                                    <span class="stop-name-with-flag">${escapeHtml(s.name)}${renderForeignFlag(s)}</span>
                                    ${renderStopMeta(s)}
                                    ${flagBadges}
                                </span>
                            </div>
                        `;
                    }).join('');
                    fullStops.dataset.loaded = '1';
                } finally {
                    btn.disabled = false;
                }
            }

            if (cachedInfo) {
                if (cachedInfo.customLayout) renderCustomVehicleLayout(compWrap, cachedInfo.customLayout, trip);
                else renderInlineComposition(compWrap, cachedInfo.composition);
                renderInlineServiceInfo(serviceWrap, trip, cachedInfo);
            } else {
                renderInlineServiceInfo(serviceWrap, trip, isRail ? { loading: true } : null);
            }

            wrap.classList.add('open');
            btn.classList.add('expanded');

            if (!cachedInfo) {
                const info = await infoPromise;
                if (info?.customLayout) renderCustomVehicleLayout(compWrap, info.customLayout, trip);
                else renderInlineComposition(compWrap, info?.composition || null);
                renderInlineServiceInfo(serviceWrap, trip, info);
            }
        });
    });

    container.querySelectorAll('.leg-copy-code-btn').forEach(btn => {
        btn.addEventListener('click', async () => {
            const code = btn.dataset.code || '';
            if (!code) return;
            try {
                if (navigator.clipboard && navigator.clipboard.writeText) {
                    await navigator.clipboard.writeText(code);
                } else {
                    const ta = document.createElement('textarea');
                    ta.value = code;
                    ta.style.position = 'fixed';
                    ta.style.opacity = '0';
                    document.body.appendChild(ta);
                    ta.select();
                    document.execCommand('copy');
                    ta.remove();
                }
            } catch { /* ignore clipboard errors */ }
            const labelEl = btn.querySelector('.leg-copy-code-label');
            if (labelEl) {
                labelEl.textContent = t('copied');
                btn.classList.add('copied');
                clearTimeout(btn._copyTimer);
                btn._copyTimer = setTimeout(() => {
                    labelEl.textContent = t('copy_connection_code');
                    btn.classList.remove('copied');
                }, 1800);
            }
        });
    });
}

window.OpenTransitLegCard = {
    renderHtml: renderTransitLegCardHtml,
    wireContainer: wireLegCardInteractions
};

let activeMapData = null;
let activeMapJourney = null;

async function openJourneyMap(data, journey) {
    activeMapData = data;
    activeMapJourney = journey;
    mapModalTitle.textContent = `${data.origin.name} → ${data.target.name}`;
    mapModalSubtitle.textContent = `${journey.departureTime} – ${journey.arrivalTime} (${formatDuration(journey.durationMinutes)})`;
    mapModal.classList.remove('hidden');

    if (!routeMap) {
        routeMap = L.map('route-map', { zoomControl: true });
        L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}', {
            maxZoom: 16,
            attribution: '&copy; Esri'
        }).addTo(routeMap);
        L.tileLayer('https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}', {
            maxZoom: 16
        }).addTo(routeMap);
        zonesLayerGroup = L.layerGroup().addTo(routeMap);
        pidZonesLayerGroup = L.layerGroup().addTo(routeMap);
        idsJmkZonesLayerGroup = L.layerGroup().addTo(routeMap);
        idolZonesLayerGroup = L.layerGroup().addTo(routeMap);
        metroLayerGroup = L.layerGroup().addTo(routeMap);
        routeLayerGroup = L.layerGroup().addTo(routeMap);
    }

    zonesLayerGroup.clearLayers();
    pidZonesLayerGroup.clearLayers();
    idsJmkZonesLayerGroup.clearLayers();
    idolZonesLayerGroup.clearLayers();
    metroLayerGroup.clearLayers();
    routeLayerGroup.clearLayers();
    setTimeout(() => routeMap.invalidateSize(), 50);

    activeJourneyTariff = journey.iredoTickets?.length ? journey.iredoTickets : (journey.iredoTariff ? [journey.iredoTariff] : null);
    activeJourneyPidTariff = journey.pidTariff || null;
    activeJourneyIdsJmkTariff = journey.idsJmkTariff || null;
    activeJourneyIdolZones = journey.idolZones || null;

    const hasIredo = Boolean(journey.iredoTickets?.length || journey.iredoTariff || (journey.iredoFromZone && journey.iredoToZone));
    const hasPid = Boolean(journey.pidTariff);
    const hasIdsJmk = Boolean(journey.idsJmkTariff);
    const hasIdol = Boolean(journey.idolTariff || (journey.idolFromZone && journey.idolToZone));
    const inCountryMetroArea = journey.legs.some(l => {
        for (const s of [l.departureStop, l.arrivalStop]) {
            if (!s?.latitude || !s?.longitude) continue;
            const lat = s.latitude, lon = s.longitude;
            if (selectedCountry === 'nl') {
                if ((lat >= 52.25 && lat <= 52.45 && lon >= 4.75 && lon <= 5.05) ||
                    (lat >= 51.82 && lat <= 52.12 && lon >= 4.22 && lon <= 4.65)) return true;
            } else if (selectedCountry === 'ch') {
                if (lat >= 46.48 && lat <= 46.58 && lon >= 6.55 && lon <= 6.70) return true; // Lausanne M1/M2
            } else if (selectedCountry === 'dk') {
                if (lat >= 55.60 && lat <= 55.74 && lon >= 12.45 && lon <= 12.67) return true; // Copenhagen M1-M4
            }
        }
        return false;
    });
    const hasMetro = hasPid || inCountryMetroArea || journey.legs.some(l => l.trip?.routeType === 1 || l.trip?.routeType === 401);
    const hasWalk = journey.legs.some(l => l.isTransfer);

    if (legendMetro) {
        const metroLegendByCountry = {
            nl: '<span class="legend-dots"><i style="background:#00ff66"></i><i style="background:#ff5514"></i><i style="background:#008cff"></i><i style="background:#ff002b"></i><i style="background:#ffd000"></i></span>Metro NL (50–54, A–E)',
            ch: '<span class="legend-dots"><i style="background:#008cff"></i><i style="background:#ff002b"></i></span>Metro Lausanne (M1 / M2)',
            dk: '<span class="legend-dots"><i style="background:#00ff66"></i><i style="background:#ffd000"></i><i style="background:#ff002b"></i><i style="background:#008cff"></i></span>Metro København (M1–M4)'
        };
        legendMetro.innerHTML = metroLegendByCountry[selectedCountry]
            || '<span class="legend-dots"><i style="background:#00ff66"></i><i style="background:#ffd000"></i><i style="background:#ff002b"></i></span>Metro A / B / C';
    }

    mapZonesBtn.classList.toggle('hidden', !hasIredo);
    legendIredo.classList.toggle('hidden', !hasIredo);
    mapPidBtn.classList.toggle('hidden', !hasPid);
    legendPid.classList.toggle('hidden', !hasPid);
    mapIdsJmkBtn.classList.toggle('hidden', !hasIdsJmk);
    legendIdsJmk.classList.toggle('hidden', !hasIdsJmk);
    mapIdolBtn.classList.toggle('hidden', !hasIdol);
    legendIdol.classList.toggle('hidden', !hasIdol);
    mapMetroBtn.classList.toggle('hidden', !hasMetro);
    legendMetro.classList.toggle('hidden', !hasMetro);
    legendWalk.classList.toggle('hidden', !hasWalk);

    if (showIredoZones && hasIredo) loadIredoZonesLayer(activeJourneyTariff);
    if (showPidZones && hasPid) loadPidZonesLayer(activeJourneyPidTariff);
    if (showIdsJmkZones && hasIdsJmk) loadIdsJmkZonesLayer(activeJourneyIdsJmkTariff);
    if (showIdolZones && hasIdol) loadIdolZonesLayer(activeJourneyIdolZones);
    if (showMetroLines && hasMetro) loadMetroLinesLayer();

    const bounds = [];
    if (!window._walkRouteCache) window._walkRouteCache = new Map();

    for (const leg of journey.legs) {
        if (leg.isTransfer) {
            const fromLat = leg.departureStop.latitude;
            const fromLon = leg.departureStop.longitude;
            const toLat = leg.arrivalStop.latitude;
            const toLon = leg.arrivalStop.longitude;
            if (fromLat && fromLon && toLat && toLon) {
                const prof = leg.isBike ? 'bike' : 'foot';
                let walkPts = [[fromLat, fromLon], [toLat, toLon]];
                let popupTxt = leg.isBike
                    ? t('map_popup_bike_est', { min: leg.durationMinutes })
                    : t('map_popup_walk_est', { min: leg.durationMinutes });
                const cacheKey = `${prof}:${fromLat.toFixed(4)},${fromLon.toFixed(4)}->${toLat.toFixed(4)},${toLon.toFixed(4)}`;
                try {
                    let data = window._walkRouteCache.get(cacheKey);
                    if (!data) {
                        const res = await fetch(`/api/walk-route?fromLat=${fromLat}&fromLon=${fromLon}&toLat=${toLat}&toLon=${toLon}&profile=${prof}`);
                        if (res.ok) {
                            data = await res.json();
                            window._walkRouteCache.set(cacheKey, data);
                        }
                    }
                    if (data?.coordinates?.length >= 2) {
                        walkPts = data.coordinates;
                        popupTxt = leg.isBike
                            ? t('map_popup_bike_exact', { km: (data.distanceMeters / 1000).toFixed(1), min: data.durationMinutes })
                            : t('map_popup_walk_exact', { m: data.distanceMeters, min: data.durationMinutes });
                    }
                } catch {
                    // fallback to straight line
                }

                L.polyline(walkPts, {
                    color: leg.isBike ? '#f59e0b' : '#94a3b8',
                    weight: leg.isBike ? 4 : 3.5,
                    dashArray: leg.isBike ? '8, 6' : '6, 8',
                    opacity: 0.92
                }).bindPopup(escapeHtml(popupTxt)).addTo(routeLayerGroup);
                bounds.push(...walkPts);
            }
            continue;
        }

        const badge = formatTripBadge(leg.trip);
        let segStops = [
            { ...leg.departureStop, time: leg.departureTime },
            { ...leg.arrivalStop, time: leg.arrivalTime }
        ];

        const tripId = leg.trip?.tripId;
        if (tripId !== undefined) {
            try {
                let tripData = tripStopsCache.get(String(tripId));
                if (!tripData) {
                    const res = await fetch(`/api/trips/${tripId}/stops?country=${encodeURIComponent(selectedCountry)}`);
                    if (res.ok) {
                        tripData = await res.json();
                        tripStopsCache.set(String(tripId), tripData);
                    }
                }
                if (tripData?.stops?.length) {
                    const startPos = tripData.stops.findIndex(s => s.index === leg.departureStop.index);
                    const endPos = tripData.stops.findIndex((s, i) => i >= Math.max(0, startPos) && s.index === leg.arrivalStop.index);
                    if (startPos !== -1 && endPos !== -1 && endPos >= startPos) {
                        segStops = tripData.stops.slice(startPos, endPos + 1);
                    }
                }
            } catch {
                // fallback to endpoint coordinates
            }
        }

        const validSegStops = segStops.filter(s => s.latitude && s.longitude);
        const shapeMap = new Map();
        if (Array.isArray(tripData?.segmentShapes)) {
            for (const sh of tripData.segmentShapes) {
                if (Array.isArray(sh.points) && sh.points.length >= 2) {
                    shapeMap.set(`${sh.fromIndex}->${sh.toIndex}`, sh.points);
                }
            }
        }
        let usedCommunityShape = false;
        const pts = [];
        for (let i = 0; i < validSegStops.length; i++) {
            const cur = validSegStops[i];
            if (i === 0) {
                pts.push([cur.latitude, cur.longitude]);
            } else {
                const prev = validSegStops[i - 1];
                const segPts = shapeMap.get(`${prev.index}->${cur.index}`);
                if (segPts && segPts.length >= 2) {
                    usedCommunityShape = true;
                    for (let k = 1; k < segPts.length; k++) pts.push(segPts[k]);
                } else {
                    pts.push([cur.latitude, cur.longitude]);
                }
            }
        }

        const legColor = getPragueMetroColor(leg.trip) || '#0044FF';
        const legMidColor = getPragueMetroColor(leg.trip) || '#008CFF';

        if (pts.length >= 2) {
            const commTag = usedCommunityShape
                ? `<br><span style="color:#38bdf8;font-size:11px;font-weight:600">${currentLang === 'en' ? 'Exact route (community)' : 'Přesná trasa (komunita)'}</span>`
                : '';
            L.polyline(pts, {
                color: legColor,
                weight: 4,
                opacity: 0.95
            }).bindPopup(`<strong>${escapeHtml(badge.label)}</strong><br>${escapeHtml(leg.trip?.headsign || '')}${commTag}`).addTo(routeLayerGroup);
            bounds.push(...pts);
        }

        segStops.forEach((s, i) => {
            if (!s.latitude || !s.longitude) return;
            const isEndpoint = i === 0 || i === segStops.length - 1;
            const marker = L.circleMarker([s.latitude, s.longitude], {
                radius: isEndpoint ? 7 : 4,
                color: '#ffffff',
                weight: isEndpoint ? 2 : 1,
                fillColor: isEndpoint ? legColor : legMidColor,
                fillOpacity: 1
            }).bindPopup(`<strong>${escapeHtml(s.name)}</strong><br>${s.time}${s.platformCode ? ` • ${escapeHtml(s.platformCode)}` : ''}${s.zoneId ? ` • ${escapeHtml(s.zoneId)}` : ''}`);
            marker.addTo(routeLayerGroup);
        });

        if (leg.trip?.liveLatitude && leg.trip?.liveLongitude) {
            const dMin = leg.trip.liveDelaySeconds != null ? Math.round(Number(leg.trip.liveDelaySeconds) / 60) : 0;
            const dText = dMin >= 1 ? `+${dMin} min` : (dMin <= -1 ? `${dMin} min` : t('ontime'));
            const liveColor = dMin >= 5 ? '#ef4444' : (dMin >= 1 ? '#f59e0b' : '#22c55e');
            const liveIcon = L.divIcon({
                className: '',
                html: `<div class="live-veh-pin" style="background:${liveColor}"><span>${escapeHtml(badge.label)}</span><span>${escapeHtml(dText)}</span></div>`,
                iconSize: [0, 0],
                iconAnchor: [32, 12]
            });
            L.marker([leg.trip.liveLatitude, leg.trip.liveLongitude], { icon: liveIcon })
                .bindPopup(`<strong>${escapeHtml(badge.label)} (LIVE GPS)</strong><br>${escapeHtml(t('map_live_status', { status: dText }))}${leg.trip.liveDelayStopName ? `<br>${escapeHtml(t('map_live_last', { stop: leg.trip.liveDelayStopName }))}` : ''}`)
                .addTo(routeLayerGroup);
            bounds.push([leg.trip.liveLatitude, leg.trip.liveLongitude]);
        }
    }

    if (bounds.length > 0) {
        routeMap.fitBounds(bounds, { padding: [36, 36] });
    }
}

async function loadIredoZonesLayer(tariffOrList) {
    if (!zonesLayerGroup) return;
    zonesLayerGroup.clearLayers();
    if (!showIredoZones) return;

    const list = Array.isArray(tariffOrList) ? tariffOrList : (tariffOrList ? [tariffOrList] : []);
    const overSet = new Set();
    const endpointSet = new Set();
    for (const t of list) {
        if (t?.overzones) {
            for (const p of String(t.overzones).split('|')) {
                if (p.trim()) overSet.add(p.trim());
            }
        }
        if (t?.fromOredoZoneId) {
            overSet.add(String(t.fromOredoZoneId));
            endpointSet.add(String(t.fromOredoZoneId));
        }
        if (t?.toOredoZoneId) {
            overSet.add(String(t.toOredoZoneId));
            endpointSet.add(String(t.toOredoZoneId));
        }
    }

    const params = new URLSearchParams();
    if (overSet.size > 0) params.set('overzones', Array.from(overSet).join('|'));
    if (endpointSet.size > 0) params.set('endpointIds', Array.from(endpointSet).join('|'));

    try {
        const res = await fetch(`/api/iredo-zones?${params}`);
        if (!res.ok) return;
        const payload = await res.json();
        if (!showIredoZones) return;

        for (const z of payload.zones) {
            if (!z.allowed || !z.polygon || z.polygon.length < 3) continue;
            const style = z.isEndpoint
                ? { color: '#60a5fa', weight: 2, opacity: 0.95, fillColor: '#3b82f6', fillOpacity: 0.32 }
                : { color: '#3b82f6', weight: 1.5, opacity: 0.75, fillColor: '#3b82f6', fillOpacity: 0.14 };
            L.polygon(z.polygon, style)
                .bindTooltip(escapeHtml(z.name), { sticky: true })
                .addTo(zonesLayerGroup);
        }
    } catch {
        // ignore map overlay errors
    }
}

mapZonesBtn.addEventListener('click', () => {
    showIredoZones = !showIredoZones;
    mapZonesBtn.classList.toggle('active', showIredoZones);
    if (showIredoZones) loadIredoZonesLayer(activeJourneyTariff);
    else if (zonesLayerGroup) zonesLayerGroup.clearLayers();
});

async function loadPidZonesLayer(pidTariff) {
    if (!pidZonesLayerGroup) return;
    pidZonesLayerGroup.clearLayers();
    if (!showPidZones) return;

    const params = new URLSearchParams();
    if (pidTariff?.zones?.length) {
        params.set('zones', pidTariff.zones.join(','));
    }

    try {
        const res = await fetch(`/api/pid-zones?${params}`);
        if (!res.ok) return;
        const payload = await res.json();
        if (!showPidZones) return;

        const orderedZones = [...payload.zones].filter(z => z.isActive && z.polygon && z.polygon.length >= 3).reverse();
        for (const z of orderedZones) {
            const style = { color: '#f87171', weight: 2, opacity: 0.9, fillColor: '#ef4444', fillOpacity: 0.16 };
            const rings = (z.hole && z.hole.length >= 3) ? [z.polygon, z.hole] : z.polygon;
            L.polygon(rings, style)
                .bindTooltip(escapeHtml(t('map_pid_zone', { zone: z.zone })), { sticky: true })
                .addTo(pidZonesLayerGroup);
        }
    } catch {
        // ignore
    }
}

async function loadMetroLinesLayer() {
    if (!metroLayerGroup) return;
    metroLayerGroup.clearLayers();
    if (!showMetroLines) return;

    try {
        const res = await fetch(`/api/metro-lines?country=${encodeURIComponent(selectedCountry)}`);
        if (!res.ok) return;
        const payload = await res.json();
        if (!showMetroLines) return;

        for (const line of payload.lines) {
            const pts = line.stations
                .filter(s => s.lat && s.lon)
                .map(s => [s.lat, s.lon]);
            if (pts.length < 2) continue;

            L.polyline(pts, {
                color: line.color,
                weight: 4,
                opacity: 0.85
            }).bindTooltip(`Metro ${escapeHtml(line.line)}`, { sticky: true }).addTo(metroLayerGroup);

            for (const s of line.stations) {
                if (!s.lat || !s.lon) continue;
                L.circleMarker([s.lat, s.lon], {
                    radius: 4,
                    color: '#121212',
                    weight: 1.5,
                    fillColor: line.color,
                    fillOpacity: 1
                }).bindTooltip(`${escapeHtml(s.name)} (Metro ${escapeHtml(line.line)})`).addTo(metroLayerGroup);
            }
        }
    } catch {
        // ignore
    }
}

mapPidBtn.addEventListener('click', () => {
    showPidZones = !showPidZones;
    mapPidBtn.classList.toggle('active', showPidZones);
    if (showPidZones) loadPidZonesLayer(activeJourneyPidTariff);
    else if (pidZonesLayerGroup) pidZonesLayerGroup.clearLayers();
});

async function loadIdsJmkZonesLayer(jmkTariff) {
    if (!idsJmkZonesLayerGroup) return;
    idsJmkZonesLayerGroup.clearLayers();
    if (!showIdsJmkZones || !jmkTariff?.zones?.length) return;

    const params = new URLSearchParams({ zones: jmkTariff.zones.join(',') });
    try {
        const res = await fetch(`/api/idsjmk-zones?${params}`);
        if (!res.ok) return;
        const payload = await res.json();
        if (!showIdsJmkZones) return;

        for (const z of payload.zones) {
            if (!z.isActive || !z.polygon || z.polygon.length < 3) continue;
            const style = { color: '#34d399', weight: 2, opacity: 0.9, fillColor: '#10b981', fillOpacity: 0.16 };
            L.polygon(z.polygon, style)
                .bindTooltip(escapeHtml(t('map_idsjmk_zone', { zone: z.zone })), { sticky: true })
                .addTo(idsJmkZonesLayerGroup);
        }
    } catch {
        // ignore
    }
}

mapIdsJmkBtn.addEventListener('click', () => {
    showIdsJmkZones = !showIdsJmkZones;
    mapIdsJmkBtn.classList.toggle('active', showIdsJmkZones);
    if (showIdsJmkZones) loadIdsJmkZonesLayer(activeJourneyIdsJmkTariff);
    else if (idsJmkZonesLayerGroup) idsJmkZonesLayerGroup.clearLayers();
});

async function loadIdolZonesLayer(idolZones) {
    if (!idolZonesLayerGroup) return;
    idolZonesLayerGroup.clearLayers();
    if (!showIdolZones || !idolZones?.length) return;

    const params = new URLSearchParams({ zones: idolZones.join(',') });
    try {
        const res = await fetch(`/api/idol-zones?${params}`);
        if (!res.ok) return;
        const payload = await res.json();
        if (!showIdolZones) return;

        for (const z of payload.zones) {
            if (!z.isActive || !z.polygon || z.polygon.length < 3) continue;
            const style = { color: '#fbbf24', weight: 2, opacity: 0.9, fillColor: '#f59e0b', fillOpacity: 0.16 };
            L.polygon(z.polygon, style)
                .bindTooltip(escapeHtml(t('map_idol_zone', { zone: z.zone })), { sticky: true })
                .addTo(idolZonesLayerGroup);
        }
    } catch {
        // ignore
    }
}

mapIdolBtn.addEventListener('click', () => {
    showIdolZones = !showIdolZones;
    mapIdolBtn.classList.toggle('active', showIdolZones);
    if (showIdolZones) loadIdolZonesLayer(activeJourneyIdolZones);
    else if (idolZonesLayerGroup) idolZonesLayerGroup.clearLayers();
});

mapMetroBtn.addEventListener('click', () => {
    showMetroLines = !showMetroLines;
    mapMetroBtn.classList.toggle('active', showMetroLines);
    if (showMetroLines) loadMetroLinesLayer();
    else if (metroLayerGroup) metroLayerGroup.clearLayers();
});

function closeMapModal() {
    mapModal.classList.add('hidden');
}

const TRIP_ATTR_DEFS = [
    { bit: 1 << 0,  icon: 'accessible',                textKey: 'attr_wheelchair' },
    { bit: 1 << 1,  icon: 'bedtime',                   textKey: 'attr_night' },
    { bit: 1 << 2,  icon: 'commute',                   textKey: 'attr_regional' },
    { bit: 1 << 3,  icon: 'alt_route',                 textKey: 'attr_replacement' },
    { bit: 1 << 4,  icon: 'event_note',                textKey: 'attr_limited' },
    { bit: 1 << 5,  icon: 'close',                     textKey: 'attr_request_stops' },
    { bit: 1 << 6,  icon: 'call',                      textKey: 'attr_booking_required' },
    { bit: 1 << 7,  icon: 'login',                     textKey: 'attr_boarding_only' },
    { bit: 1 << 8,  icon: 'logout',                    textKey: 'attr_alighting_only' },
    { bit: 1 << 9,  icon: 'handshake',                 textKey: 'attr_guaranteed_conn' },
    { bit: 1 << 10, icon: 'airline_seat_recline_normal', textKey: 'attr_through_carriage' },
];

let activeTripInfoTrip = null;
let activeTripInfoExtra = null;
const tripInfoInFlight = new Map();

async function fetchTripInfo(tripId) {
    if (tripId == null) return null;
    const cacheKey = `${selectedCountry}:${tripId}`;
    if (tripInfoCache.has(cacheKey)) return tripInfoCache.get(cacheKey);
    if (tripInfoInFlight.has(cacheKey)) return tripInfoInFlight.get(cacheKey);
    const p = fetch(`/api/trip-info?tripId=${encodeURIComponent(tripId)}&country=${encodeURIComponent(selectedCountry)}`)
        .then(res => res.ok ? res.json() : null)
        .then(info => {
            if (info) tripInfoCache.set(cacheKey, info);
            return info;
        })
        .catch(() => null)
        .finally(() => tripInfoInFlight.delete(cacheKey));
    tripInfoInFlight.set(cacheKey, p);
    return p;
}

function buildTripInfoRowsHtml(trip, extra) {
    const attrs = Number(extra?.attributes ?? trip.attributes ?? (trip.wheelchairAccessible ? 1 : 0));
    const rows = [];

    const disruptions = extra?.disruptions?.length ? extra.disruptions : (trip.disruptions || []);
    if (disruptions.length > 0) {
        rows.push(`<div class="trip-info-section-label">${escapeHtml(t('disruptions_section'))}</div>`);
        for (const d of disruptions) {
            const sevCls = d.severity === 'severe' ? ' severe' : '';
            const descHtml = d.description ? `<div style="font-size:12px;color:var(--text-secondary);margin-top:2px">${escapeHtml(d.description)}</div>` : '';
            const linkHtml = d.url ? `<div style="margin-top:4px"><a href="${escapeHtml(d.url)}" target="_blank" rel="noopener" style="color:var(--accent-primary);font-size:12px">${escapeHtml(t('disruption_detail', { source: d.source || 'PID' }))}</a></div>` : '';
            rows.push(`<div class="trip-info-row disruption${sevCls}"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-triangle_warning"></use></svg><div><strong>${escapeHtml(d.title)}</strong>${descHtml}${linkHtml}</div></div>`);
        }
    }

    for (const def of TRIP_ATTR_DEFS) {
        if ((attrs & def.bit) !== 0) {
            rows.push(`<div class="trip-info-row">${ci(def.icon)}<span>${escapeHtml(t(def.textKey))}</span></div>`);
        }
    }

    if (extra?.amenities?.length > 0) {
        rows.push(`<div class="trip-info-section-label">${escapeHtml(t('train_amenities_section'))}</div>`);
        for (const a of extra.amenities) {
            const restCls = a.isRestriction ? ' restriction' : '';
            rows.push(`<div class="trip-info-row${restCls}">${ci(a.icon || 'train')}<span>${escapeHtml(a.text)}</span></div>`);
        }
    } else if (extra?.loading) {
        rows.push(`<div class="trip-info-row muted"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-hourglass"></use></svg><span>${escapeHtml(t('loading_train_amenities'))}</span></div>`);
    }

    const agencyName = extra?.agencyName || trip.agencyName;
    if (agencyName) {
        rows.push(`<div class="trip-info-row"><svg class="icon" aria-hidden="true"><use href="coolicons.svg#ci-building_office"></use></svg><span>${escapeHtml(t('operator_label', { name: agencyName }))}</span></div>`);
    }

    if (rows.length === 0) {
        rows.push(`<div class="trip-info-row muted"><svg class="icon icon-outlined" aria-hidden="true"><use href="coolicons.svg#ci-circle_info"></use></svg><span>${escapeHtml(t('no_special_notes'))}</span></div>`);
    }

    return rows.join('');
}

function renderInlineServiceInfo(container, trip, extra) {
    if (!container) return;
    container.innerHTML = `
        <div class="leg-service-info-header">
            ${ci('info', 'icon-outlined')}
            <span>${escapeHtml(t('service_info_title'))}</span>
        </div>
        <div class="leg-service-info-list">
            ${buildTripInfoRowsHtml(trip, extra)}
        </div>
        <div class="leg-reports-panel" data-trip-id="${trip?.tripId || ''}"></div>
    `;
    const repPanel = container.querySelector('.leg-reports-panel');
    if (repPanel && trip?.tripId) {
        const card = container.closest('.leg-card');
        const cc = (card?.querySelector('.leg-reports-strip')?.dataset.country || selectedCountry || 'cz').toLowerCase();
        const list = extra?.reports || tripReportsCache.get(`${cc}:${trip.tripId}`) || [];
        if (extra?.reports) tripReportsCache.set(`${cc}:${trip.tripId}`, extra.reports);
        renderInlineReportsPanel(repPanel, trip, cc, list);
    }
    container.classList.remove('hidden');
}

function svgCoolicon(iconName, x, y, size = 14, color = '#94a3b8') {
    const id = COOLICON_MAP[iconName] || iconName || 'circle_info';
    return `<g style="color:${color}" aria-hidden="true"><use href="coolicons.svg#ci-${id}" x="${x}" y="${y}" width="${size}" height="${size}"/></g>`;
}

function svgFacilityBox(x, y, w, h, icons, badgeText = '', accent = '#475569', dashed = false) {
    const strokeDash = dashed ? ' stroke-dasharray="4 3"' : '';
    const iconSize = 15;
    const gap = 4;
    const totalW = icons.length * iconSize + Math.max(0, icons.length - 1) * gap + (badgeText ? 22 : 0);
    let curX = x + (w - totalW) / 2;
    const iconY = y + (h - iconSize) / 2;
    const iconsHtml = icons.map(ic => {
        const html = svgCoolicon(ic.name, curX, iconY, iconSize, ic.color || '#cbd5e1');
        curX += iconSize + gap;
        return html;
    }).join('');
    const badgeHtml = badgeText
        ? `<text x="${curX + 2}" y="${y + h / 2 + 4}" fill="#e2e8f0" font-size="11" font-weight="700" font-family="Inter, sans-serif">${escapeHtml(badgeText)}</text>`
        : '';
    return `
        <g class="svg-facility">
            <rect x="${x}" y="${y}" width="${w}" height="${h}" rx="6" fill="rgba(255,255,255,0.035)" stroke="${accent}" stroke-width="1"${strokeDash}/>
            ${iconsHtml}
            ${badgeHtml}
        </g>
    `;
}

function svgTable(x, y, w, h) {
    return `<rect class="svg-table" x="${x}" y="${y}" width="${w}" height="${h}" rx="3"/>`;
}

function svgSeat(opts) {
    const { num, x, y, w, h, facing, pos, features } = opts;
    const isSide = facing === 'down' || facing === 'up';
    let backrestSvg;
    let numCx;
    let numCy;
    if (isSide) {
        const backY = facing === 'down' ? y : (y + h - 4);
        backrestSvg = `<rect class="seat-backrest" x="${x + 2}" y="${backY}" width="${w - 4}" height="4" rx="2"/>`;
        numCx = x + w / 2;
        numCy = facing === 'down' ? (y + h / 2 + 5) : (y + h / 2 + 2);
    } else {
        const backX = facing === 'forward' ? x : (x + w - 4);
        backrestSvg = `<rect class="seat-backrest" x="${backX}" y="${y + 2}" width="4" height="${h - 4}" rx="2"/>`;
        numCx = facing === 'forward' ? (x + w / 2 + 1.5) : (x + w / 2 - 1.5);
        numCy = y + h / 2 + 3.5;
    }
    const featStr = (features || []).join(',');
    const facingKey = isSide ? 'comp_facing_side' : (facing === 'forward' ? 'comp_facing_fwd' : 'comp_facing_bwd');
    const aria = `${t('comp_seat_selected', { num })}, ${t('comp_pos_' + pos)}, ${t(facingKey)}`;
    return `
        <g class="seat-node" tabindex="0" role="button" data-seat="${num}" data-pos="${pos}" data-facing="${facing}" data-features="${escapeHtml(featStr)}" aria-label="${escapeHtml(aria)}">
            <rect class="seat-cushion" x="${x}" y="${y}" width="${w}" height="${h}" rx="4"/>
            ${backrestSvg}
            <text class="seat-num" x="${numCx}" y="${numCy}" text-anchor="middle">${num}</text>
        </g>
    `;
}

function getBaseCarFeatures(car) {
    const feats = [];
    const am = new Set(car.amenities || []);
    if (am.has('power')) feats.push('power');
    if (am.has('wifi')) feats.push('wifi');
    if (car.zoneHighlight === 'screen') feats.push('screen');
    if (car.zoneHighlight === 'quiet') feats.push('quiet');
    if (car.zoneHighlight === 'kids') feats.push('kids');
    return feats;
}

function renderExactSvgFloorplan(car) {
    const plan = car.exactPlan;
    const accent = car.accent || '#38BDF8';
    const vw = Number(plan.viewW) || 240;
    const vh = Number(plan.viewH) || 720;

    // Rotate 90° CCW from vertical (vw x vh, front at top y=0) to horizontal (vh x vw, front on right x=vh)
    const svgW = vh;
    const svgH = vw;
    const padX = 10;
    const padY = 8;
    const hullX = padX;
    const hullY = padY;
    const hullW = svgW - padX * 2;
    const hullH = svgH - padY * 2;
    const inL = hullX + 4;
    const inR = hullX + hullW - 4;
    const inT = hullY + 4;
    const inB = hullY + hullH - 4;

    const toHRect = (x, y, w, h) => {
        const rx = vh - (y + h);
        const ry = x;
        const rw = h;
        const rh = w;
        const x1 = Math.max(inL, Math.min(inR, rx));
        const y1 = Math.max(inT, Math.min(inB, ry));
        const x2 = Math.max(inL, Math.min(inR, rx + rw));
        const y2 = Math.max(inT, Math.min(inB, ry + rh));
        if (x2 - x1 < 2 || y2 - y1 < 2) return null;
        return { x: x1, y: y1, w: x2 - x1, h: y2 - y1 };
    };

    const parts = [];
    // Gangway bellows (rear left, front right)
    parts.push(`<rect x="2" y="${(svgH / 2 - 22).toFixed(1)}" width="8" height="44" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>`);
    parts.push(`<rect x="${(svgW - 10).toFixed(1)}" y="${(svgH / 2 - 22).toFixed(1)}" width="8" height="44" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>`);
    // Main hull
    parts.push(`<rect x="${hullX}" y="${hullY}" width="${hullW}" height="${hullH}" rx="12" fill="#171a21" stroke="#475063" stroke-width="1.8"/>`);
    const facilities = Array.isArray(plan.facilities) ? plan.facilities : [];
    const hasClassSections = facilities.some(f => f.type === 'class_business' || f.type === 'class_relax');
    // Top & bottom accent stripes (replaced by per-section rails when coach has split classes)
    if (!hasClassSections) {
        parts.push(`<line x1="${hullX + 36}" y1="${hullY + 2}" x2="${hullX + hullW - 36}" y2="${hullY + 2}" stroke="${escapeHtml(accent)}" stroke-width="2.2" stroke-opacity="0.75"/>`);
        parts.push(`<line x1="${hullX + 36}" y1="${hullY + hullH - 2}" x2="${hullX + hullW - 36}" y2="${hullY + hullH - 2}" stroke="${escapeHtml(accent)}" stroke-width="2.2" stroke-opacity="0.75"/>`);
    }

    // 1. Class section zones (e.g. Business vs Relax in combo coaches) drawn underneath everything
    const sectionBadges = [];
    for (const f of facilities) {
        if (f.type !== 'class_business' && f.type !== 'class_relax') continue;
        const r = toHRect(f.x, f.y, f.w, f.h);
        if (!r) continue;
        const isBiz = f.type === 'class_business';
        const secCol = isBiz ? '#fbbf24' : '#fb923c';
        const secFill = isBiz ? 'rgba(251,191,36,0.06)' : 'rgba(251,146,60,0.06)';
        const secBorder = isBiz ? 'rgba(251,191,36,0.38)' : 'rgba(251,146,60,0.38)';
        parts.push(`<rect x="${r.x.toFixed(1)}" y="${r.y.toFixed(1)}" width="${r.w.toFixed(1)}" height="${r.h.toFixed(1)}" rx="6" fill="${secFill}" stroke="${secBorder}" stroke-width="1.1"/>`);
        parts.push(`<line x1="${(r.x + 6).toFixed(1)}" y1="${hullY + 2}" x2="${(r.x + r.w - 6).toFixed(1)}" y2="${hullY + 2}" stroke="${secCol}" stroke-width="2.6" stroke-opacity="0.9"/>`);
        parts.push(`<line x1="${(r.x + 6).toFixed(1)}" y1="${hullY + hullH - 2}" x2="${(r.x + r.w - 6).toFixed(1)}" y2="${hullY + hullH - 2}" stroke="${secCol}" stroke-width="2.6" stroke-opacity="0.9"/>`);
        if (f.label) {
            const lbl = String(f.label);
            const pillW = Math.max(54, lbl.length * 6.2 + 16);
            const pillX = r.x + (r.w - pillW) / 2;
            const pillY = hullY - 5.5;
            sectionBadges.push(
                `<rect x="${pillX.toFixed(1)}" y="${pillY.toFixed(1)}" width="${pillW.toFixed(1)}" height="14" rx="7" fill="#11151d" stroke="${secCol}" stroke-width="1.1"/>` +
                `<text x="${(pillX + pillW / 2).toFixed(1)}" y="${(pillY + 9.8).toFixed(1)}" text-anchor="middle" fill="${secCol}" font-size="8.2" font-weight="800" letter-spacing="0.5">${escapeHtml(lbl)}</text>`
            );
        }
    }

    // 2. Zones, WCs, racks, doors + coolicons vector icons
    const facilityIcons = [];
    for (const f of facilities) {
        if (f.type === 'table' || f.type === 'class_business' || f.type === 'class_relax') continue;
        if (f.type === 'door_step') {
            const isTop = (f.x + f.w / 2) < vw / 2;
            const wallY = isTop ? hullY : (hullY + hullH);
            const dx1 = Math.max(inL, Math.min(inR, vh - (f.y + f.h)));
            const dx2 = Math.max(inL, Math.min(inR, vh - f.y));
            parts.push(`<line x1="${dx1.toFixed(1)}" y1="${wallY}" x2="${dx2.toFixed(1)}" y2="${wallY}" stroke="#008CFF" stroke-width="2.8" stroke-dasharray="4 3"/>`);
            continue;
        }
        const r = toHRect(f.x, f.y, f.w, f.h);
        if (!r) continue;
        let fill = '#1f242e', stroke = '#3e4656', dash = '', iconId = null, iconCol = '#94a3b8', iconOpacity = 0.92;
        if (f.type === 'quiet') { fill = 'rgba(250,204,21,0.12)'; stroke = 'rgba(250,204,21,0.48)'; iconId = 'volume_off'; iconCol = '#facc15'; }
        else if (f.type === 'kids') { fill = 'rgba(251,146,60,0.14)'; stroke = 'rgba(251,146,60,0.52)'; iconId = 'baby'; iconCol = '#fb923c'; }
        else if (f.type === 'luggage_zone') { fill = '#1f242e'; stroke = '#3e4656'; dash = ' stroke-dasharray="4 3"'; iconId = 'briefcase'; iconCol = '#94a3b8'; iconOpacity = 0.65; }
        else if (f.type === 'service') { fill = '#131d30'; stroke = '#2b3c59'; iconId = 'utensils'; iconCol = '#64748b'; iconOpacity = 0.75; }
        else if (f.type === 'wc') { fill = '#1e293b'; stroke = '#475569'; iconId = 'toilet'; iconCol = '#94a3b8'; }
        else if (f.type === 'rack') { fill = '#162724'; stroke = 'rgba(52,211,153,0.6)'; iconId = 'briefcase'; iconCol = '#34d399'; }
        else if (f.type === 'wheelchair') { fill = 'rgba(56,189,248,0.12)'; stroke = 'rgba(56,189,248,0.5)'; iconId = 'wheelchair'; iconCol = '#38bdf8'; }
        parts.push(`<rect x="${r.x.toFixed(1)}" y="${r.y.toFixed(1)}" width="${r.w.toFixed(1)}" height="${r.h.toFixed(1)}" rx="4" fill="${fill}" stroke="${stroke}" stroke-width="1"${dash}/>`);
        if (iconId) {
            const icSz = Math.max(13, Math.min(24, Math.min(r.w, r.h) * 0.42));
            const ix = r.x + (r.w - icSz) / 2;
            const iy = r.y + (r.h - icSz) / 2;
            facilityIcons.push(`<use href="coolicons.svg#ci-${iconId}" x="${ix.toFixed(1)}" y="${iy.toFixed(1)}" width="${icSz.toFixed(1)}" height="${icSz.toFixed(1)}" style="color:${iconCol};opacity:${iconOpacity}" pointer-events="none"/>`);
        }
    }
    // Tables on top of zone fills
    for (const f of facilities) {
        if (f.type !== 'table') continue;
        const r = toHRect(f.x, f.y, f.w, f.h);
        if (!r) continue;
        parts.push(`<rect x="${r.x.toFixed(1)}" y="${r.y.toFixed(1)}" width="${r.w.toFixed(1)}" height="${r.h.toFixed(1)}" rx="3" fill="#4b3726" stroke="#8b6745" stroke-width="1"/>`);
    }
    // Facility & zone icons rendered above zone fills / tables
    for (const ic of facilityIcons) parts.push(ic);
    // Class section badges rendered cleanly along top rail
    for (const b of sectionBadges) parts.push(b);
    // Dividers / compartment walls
    const dividers = Array.isArray(plan.dividers) ? plan.dividers : [];
    for (const dv of dividers) {
        const x1 = Math.max(inL, Math.min(inR, vh - dv.y1));
        const y1 = Math.max(inT, Math.min(inB, dv.x1));
        const x2 = Math.max(inL, Math.min(inR, vh - dv.y2));
        const y2 = Math.max(inT, Math.min(inB, dv.x2));
        const stroke = dv.dashed ? '#64748b' : '#4b5568';
        const dash = dv.dashed ? ' stroke-dasharray="4 3"' : '';
        parts.push(`<line x1="${x1.toFixed(1)}" y1="${y1.toFixed(1)}" x2="${x2.toFixed(1)}" y2="${y2.toFixed(1)}" stroke="${stroke}" stroke-width="1.5"${dash}/>`);
    }
    // Exact clickable seats with live free/occupied status + directional headrest bar
    for (const s of plan.seats) {
        const rx = vh - (s.y + s.h);
        const ry = s.x;
        const rw = s.h;
        const rh = s.w;
        const fill = s.isFree ? '#1e3228' : '#232732';
        const stroke = s.isFree ? '#22c55e' : '#3b4354';
        const headCol = s.isFree ? '#4ade80' : '#64748b';
        const txtCol = s.isFree ? '#e2fbe8' : '#8b95a8';
        const seatLabel = s.label || String(s.num);
        const fs = Math.max(8, Math.min(11.5, Math.min(rw, rh) * (seatLabel.length >= 3 ? 0.34 : 0.40)));
        const posAttr = s.isFree ? 'free' : 'occupied';
        const facing = s.facing === 'down' ? 'down' : 'up';
        // Horizontal view has front of train on RIGHT (x=vh).
        // facing === 'up' (toward front/right) -> headrest on LEFT edge; facing === 'down' (toward rear/left) -> headrest on RIGHT edge.
        const hrW = Math.max(3.2, Math.min(5.0, rw * 0.17));
        const hrH = Math.max(8, rh - 6);
        const hrX = facing === 'up' ? (rx + 1.5) : (rx + rw - hrW - 1.5);
        const hrY = ry + (rh - hrH) / 2;
        const txtShift = facing === 'up' ? (hrW * 0.35) : (-hrW * 0.35);
        parts.push(`
            <g class="seat-node" tabindex="0" role="button" data-seat="${escapeHtml(seatLabel)}" data-pos="${posAttr}" data-facing="${facing === 'up' ? 'forward' : 'backward'}" data-feats="${escapeHtml(car.classLabel || '')}">
                <rect x="${rx.toFixed(1)}" y="${ry.toFixed(1)}" width="${rw.toFixed(1)}" height="${rh.toFixed(1)}" rx="5" fill="${fill}" stroke="${stroke}" stroke-width="1.2"/>
                <rect x="${hrX.toFixed(1)}" y="${hrY.toFixed(1)}" width="${hrW.toFixed(1)}" height="${hrH.toFixed(1)}" rx="2" fill="${headCol}" fill-opacity="0.85" pointer-events="none"/>
                <text x="${(rx + rw / 2 + txtShift).toFixed(1)}" y="${(ry + rh / 2 + fs * 0.35).toFixed(1)}" text-anchor="middle" fill="${txtCol}" font-size="${fs.toFixed(1)}" font-weight="700" pointer-events="none">${escapeHtml(seatLabel)}</text>
            </g>
        `);
    }

    return `<svg class="comp-floorplan-svg" viewBox="0 0 ${svgW.toFixed(1)} ${svgH.toFixed(1)}" role="img" aria-label="${escapeHtml(t('comp_car_label', { num: car.number }))}">${parts.join('')}</svg>`;
}

function renderCarriageFloorplanSvg(car) {
    if (car.exactPlan && Array.isArray(car.exactPlan.seats) && car.exactPlan.seats.length > 0) {
        return renderExactSvgFloorplan(car);
    }
    const accent = car.accent || '#38BDF8';
    const layout = car.layoutType || 'open_2plus2';
    const baseFeats = getBaseCarFeatures(car);
    const am = new Set(car.amenities || []);
    let seatNum = 1;
    const parts = [];

    const isMetroCar = layout.startsWith('metro_');

    if (isMetroCar) {
        const isCabFront = layout.endsWith('_cab_front');
        const isCabRear = layout.endsWith('_cab_rear');
        const isM1 = layout.startsWith('metro_m1_');
        // 4 symmetric double sliding doors on BOTH sides of every car
        const doors = [[78, 110], [242, 274], [406, 438], [570, 602]];

        const wallSegs = [];
        let cur = 28;
        for (const [d0, d1] of doors) {
            if (d0 > cur) wallSegs.push([cur, d0]);
            cur = d1;
        }
        if (652 > cur) wallSegs.push([cur, 652]);

        const couplersHtml = `
            ${!isCabRear ? '<rect x="8" y="82" width="8" height="22" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>' : ''}
            ${!isCabFront ? '<rect x="664" y="82" width="8" height="22" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>' : ''}
        `;
        const vestibulePadsHtml = doors.map(([d0, d1]) =>
            `<rect x="${d0 - 2}" y="17" width="${d1 - d0 + 4}" height="152" fill="rgba(0,140,255,0.045)"/>`
        ).join('');
        const solidWallsHtml = wallSegs.map(([w0, w1]) => `
            <line x1="${w0}" y1="16" x2="${w1}" y2="16" stroke="#475063" stroke-width="2"/>
            <line x1="${w0}" y1="170" x2="${w1}" y2="170" stroke="#475063" stroke-width="2"/>
            <line x1="${w0}" y1="18.5" x2="${w1}" y2="18.5" stroke="${escapeHtml(accent)}" stroke-width="2.5" stroke-opacity="0.8"/>
            <line x1="${w0}" y1="167.5" x2="${w1}" y2="167.5" stroke="${escapeHtml(accent)}" stroke-width="2.5" stroke-opacity="0.8"/>
        `).join('');
        const doorTracksHtml = doors.map(([d0, d1]) => {
            const mid = (d0 + d1) / 2;
            return `
                <line x1="${d0}" y1="16" x2="${d1}" y2="16" stroke="#008CFF" stroke-width="2" stroke-dasharray="4 3" stroke-opacity="0.85"/>
                <line x1="${d0}" y1="170" x2="${d1}" y2="170" stroke="#008CFF" stroke-width="2" stroke-dasharray="4 3" stroke-opacity="0.85"/>
                <text x="${mid}" y="12" text-anchor="middle" fill="#008CFF" font-size="11" font-weight="700">▾</text>
                <text x="${mid}" y="182" text-anchor="middle" fill="#008CFF" font-size="11" font-weight="700">▴</text>
            `;
        }).join('');
        // 81-71M has iconic red vertical Y-poles down the center of the aisle in door vestibules
        const centerPolesHtml = !isM1 ? doors.map(([d0, d1]) => {
            const mid = (d0 + d1) / 2;
            return `<circle cx="${mid}" cy="93" r="3.5" fill="#2d1a1f" stroke="#FF002B" stroke-width="1.2"/>`;
        }).join('') : '';

        parts.push(`
            <g class="svg-shell">
                ${couplersHtml}
                <rect x="16" y="16" width="648" height="154" rx="12" fill="#171a21"/>
                ${vestibulePadsHtml}
                <path d="M 28 16 Q 16 16 16 28 L 16 158 Q 16 170 28 170" fill="none" stroke="#475063" stroke-width="2"/>
                <path d="M 652 16 Q 664 16 664 28 L 664 158 Q 664 170 652 170" fill="none" stroke="#475063" stroke-width="2"/>
                ${solidWallsHtml}
                ${doorTracksHtml}
                ${centerPolesHtml}
                <text x="${isCabFront ? 586 : 636}" y="97" text-anchor="middle" fill="rgba(255,255,255,0.28)" font-size="14" font-weight="700">→</text>
            </g>
        `);

        const pushMetroDoublePair = (x, facing) => {
            parts.push(svgSeat({ num: seatNum++, x, y: 22, w: 17, h: 22, facing, pos: 'window', features: baseFeats }));
            parts.push(svgSeat({ num: seatNum++, x, y: 46, w: 17, h: 22, facing, pos: 'aisle', features: baseFeats }));
            parts.push(svgSeat({ num: seatNum++, x, y: 118, w: 17, h: 22, facing, pos: 'aisle', features: baseFeats }));
            parts.push(svgSeat({ num: seatNum++, x, y: 142, w: 17, h: 22, facing, pos: 'window', features: baseFeats }));
        };

        const pushMetroSinglePair = (x, facing, turnedSideways = false) => {
            parts.push(svgSeat({ num: seatNum++, x, y: 22, w: 17, h: 22, facing: turnedSideways ? 'down' : facing, pos: 'solo', features: baseFeats }));
            parts.push(svgSeat({ num: seatNum++, x, y: 142, w: 17, h: 22, facing: turnedSideways ? 'up' : facing, pos: 'solo', features: baseFeats }));
        };

        // Real Prague Metro transverse bay between doors: 1 single + (2|2 back-to-back) + 1 single on BOTH sides = 12 seats
        const pushMetroTransverseBay = (bayX, turnHalfSingles = false) => {
            pushMetroSinglePair(bayX + 4, 'forward', turnHalfSingles);
            pushMetroDoublePair(bayX + 47, 'backward');
            pushMetroDoublePair(bayX + 68, 'forward');
            pushMetroSinglePair(bayX + 111, 'backward', false);
        };

        // 81-71M center bay (between Doors 2 & 3): 6 longitudinal seats on top + 6 on bottom = 12 seats
        const pushMetroLongitudinalCenterBay = (bayX) => {
            for (let i = 0; i < 6; i++) {
                const sx = bayX + 4 + i * 21;
                parts.push(svgSeat({ num: seatNum++, x: sx, y: 22, w: 19, h: 22, facing: 'down', pos: 'window', features: baseFeats }));
            }
            for (let i = 0; i < 6; i++) {
                const sx = bayX + 4 + i * 21;
                parts.push(svgSeat({ num: seatNum++, x: sx, y: 142, w: 19, h: 22, facing: 'up', pos: 'window', features: baseFeats }));
            }
        };

        const pushMetroCab = (x, isFront) => {
            parts.push(`<rect x="${x}" y="20" width="54" height="146" rx="8" fill="#1d222c" stroke="#475063" stroke-width="1.5"/>`);
            const consoleX = isFront ? x + 42 : x + 4;
            parts.push(`<rect x="${consoleX}" y="38" width="8" height="110" rx="3" fill="#2a3140" stroke="#64748b" stroke-width="1"/>`);
            parts.push(svgCoolicon('train', x + (isFront ? 14 : 24), 85, 16, '#94a3b8'));
        };

        const pushMetroPriorityBox = (x, y, icons, borderColor) => {
            parts.push(`<rect x="${x}" y="${y}" width="34" height="46" rx="5" fill="rgba(0,140,255,0.06)" stroke="${borderColor}" stroke-width="1" stroke-dasharray="3 2"/>`);
            if (icons.length === 1) {
                parts.push(svgCoolicon(icons[0].name, x + 9, y + 15, 16, icons[0].color));
            } else {
                parts.push(svgCoolicon(icons[0].name, x + 10, y + 6, 14, icons[0].color));
                parts.push(svgCoolicon(icons[1].name, x + 10, y + 26, 14, icons[1].color));
            }
        };

        // 1. Left end (x = 20..78)
        if (isCabRear) {
            pushMetroCab(20, false);
        } else if (isCabFront) {
            // Wheelchair / stroller / bike end of Front Driving Car
            pushMetroPriorityBox(22, 22, [{ name: 'accessible', color: '#008CFF' }, { name: 'child_care', color: '#FF5514' }], '#008CFF');
            if (isM1) {
                // M1.1 keeps 2 bottom seats (40 total)
                parts.push(svgSeat({ num: seatNum++, x: 22, y: 118, w: 17, h: 22, facing: 'forward', pos: 'aisle', features: baseFeats }));
                parts.push(svgSeat({ num: seatNum++, x: 22, y: 142, w: 17, h: 22, facing: 'forward', pos: 'window', features: baseFeats }));
            } else {
                // 81-71M 2Mt has 4 spaces for wheelchairs/strollers/bikes (38 total)
                pushMetroPriorityBox(22, 118, [{ name: 'pedal_bike', color: '#00FF66' }], '#00FF66');
            }
            pushMetroSinglePair(59, 'backward', !isM1);
        } else {
            // Intermediate car left end: 2+1 on both sides = 6 seats
            pushMetroDoublePair(22, 'forward');
            pushMetroSinglePair(59, 'backward', !isM1);
        }

        // 2. Three middle bays (12 + 12 + 12 = 36 seats)
        pushMetroTransverseBay(110, !isM1);
        if (isM1) {
            pushMetroTransverseBay(274, false);
        } else {
            pushMetroLongitudinalCenterBay(274);
        }
        pushMetroTransverseBay(438, !isM1);

        // 3. Right end (x = 602..660)
        if (isCabFront) {
            pushMetroCab(606, true);
        } else if (isCabRear) {
            pushMetroSinglePair(604, 'forward', !isM1);
            pushMetroPriorityBox(624, 22, [{ name: 'accessible', color: '#008CFF' }, { name: 'child_care', color: '#FF5514' }], '#008CFF');
            if (isM1) {
                parts.push(svgSeat({ num: seatNum++, x: 641, y: 118, w: 17, h: 22, facing: 'backward', pos: 'aisle', features: baseFeats }));
                parts.push(svgSeat({ num: seatNum++, x: 641, y: 142, w: 17, h: 22, facing: 'backward', pos: 'window', features: baseFeats }));
            } else {
                pushMetroPriorityBox(624, 118, [{ name: 'pedal_bike', color: '#00FF66' }], '#00FF66');
            }
        } else {
            // Intermediate car right end: 1+2 on both sides = 6 seats
            pushMetroSinglePair(604, 'forward', !isM1);
            pushMetroDoublePair(641, 'backward');
        }

        return `<svg class="comp-floorplan-svg" viewBox="0 0 680 186" role="img" aria-label="${escapeHtml(t('comp_car_label', { num: car.number }))}">${parts.join('')}</svg>`;
    }

    // Outer carriage shell with open sliding door gaps at both vestibules (x=30..60 & x=620..650)
    parts.push(`
        <g class="svg-shell">
            <!-- Gangway bellows -->
            <rect x="6" y="70" width="10" height="46" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>
            <rect x="664" y="70" width="10" height="46" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>
            <!-- Main floor fill -->
            <rect x="16" y="16" width="648" height="154" rx="12" fill="#171a21"/>
            <!-- Vestibule subtle floor shading (completely unobstructed) -->
            <rect x="17" y="17" width="57" height="152" rx="10" fill="rgba(0,153,255,0.045)"/>
            <rect x="606" y="17" width="57" height="152" rx="10" fill="rgba(0,153,255,0.045)"/>
            <!-- Accent stripes along cabin walls -->
            <line x1="74" y1="18" x2="606" y2="18" stroke="${escapeHtml(accent)}" stroke-width="2.5" stroke-opacity="0.75"/>
            <line x1="74" y1="168" x2="606" y2="168" stroke="${escapeHtml(accent)}" stroke-width="2.5" stroke-opacity="0.75"/>
            <!-- Outer walls with explicit sliding door gaps -->
            <path d="M 30 16 L 28 16 Q 16 16 16 28 L 16 158 Q 16 170 28 170 L 30 170" fill="none" stroke="#475063" stroke-width="2"/>
            <line x1="60" y1="16" x2="620" y2="16" stroke="#475063" stroke-width="2"/>
            <line x1="60" y1="170" x2="620" y2="170" stroke="#475063" stroke-width="2"/>
            <path d="M 650 16 L 652 16 Q 664 16 664 28 L 664 158 Q 664 170 652 170 L 650 170" fill="none" stroke="#475063" stroke-width="2"/>
            <!-- Sliding door tracks -->
            <line x1="30" y1="16" x2="60" y2="16" stroke="#0099FF" stroke-width="2" stroke-dasharray="4 3" stroke-opacity="0.75"/>
            <line x1="30" y1="170" x2="60" y2="170" stroke="#0099FF" stroke-width="2" stroke-dasharray="4 3" stroke-opacity="0.75"/>
            <line x1="620" y1="16" x2="650" y2="16" stroke="#0099FF" stroke-width="2" stroke-dasharray="4 3" stroke-opacity="0.75"/>
            <line x1="620" y1="170" x2="650" y2="170" stroke="#0099FF" stroke-width="2" stroke-dasharray="4 3" stroke-opacity="0.75"/>
            <!-- Blue entry arrows -->
            <text x="45" y="12" text-anchor="middle" fill="#0099FF" font-size="11" font-weight="700">▾</text>
            <text x="45" y="182" text-anchor="middle" fill="#0099FF" font-size="11" font-weight="700">▴</text>
            <text x="635" y="12" text-anchor="middle" fill="#0099FF" font-size="11" font-weight="700">▾</text>
            <text x="635" y="182" text-anchor="middle" fill="#0099FF" font-size="11" font-weight="700">▴</text>
            <!-- Interior vestibule partition walls with open aisle doorways -->
            <line x1="74" y1="16" x2="74" y2="70" stroke="#363d4d" stroke-width="1.5"/>
            <line x1="74" y1="116" x2="74" y2="170" stroke="#363d4d" stroke-width="1.5"/>
            <line x1="606" y1="16" x2="606" y2="70" stroke="#363d4d" stroke-width="1.5"/>
            <line x1="606" y1="116" x2="606" y2="170" stroke="#363d4d" stroke-width="1.5"/>
            <!-- Travel direction indicator in right vestibule -->
            <text x="635" y="97" text-anchor="middle" fill="rgba(255,255,255,0.28)" font-size="14" font-weight="700">→</text>
        </g>
    `);

    const push2plus2Column = (x, facing, extraFeats = []) => {
        const feats = [...baseFeats, ...extraFeats];
        parts.push(svgSeat({ num: seatNum++, x, y: 24, w: 24, h: 24, facing, pos: 'window', features: feats }));
        parts.push(svgSeat({ num: seatNum++, x, y: 51, w: 24, h: 24, facing, pos: 'aisle', features: feats }));
        parts.push(svgSeat({ num: seatNum++, x, y: 111, w: 24, h: 24, facing, pos: 'aisle', features: feats }));
        parts.push(svgSeat({ num: seatNum++, x, y: 138, w: 24, h: 24, facing, pos: 'window', features: feats }));
    };

    const push2plus2TableBay = (x, extraFeats = []) => {
        const feats = [...extraFeats, 'table'];
        push2plus2Column(x, 'forward', feats);
        parts.push(svgTable(x + 26, 28, 12, 43));
        parts.push(svgTable(x + 26, 115, 12, 43));
        push2plus2Column(x + 40, 'backward', feats);
    };

    if (layout === 'business_4') {
        // WC top-left inside cabin; open walkthrough to bottom side corridor
        parts.push(svgFacilityBox(78, 22, 38, 52, [{ name: 'wc', color: '#94a3b8' }]));
        parts.push(`<line x1="122" y1="126" x2="598" y2="126" stroke="#3a4254" stroke-width="1.5"/>`);
        for (let i = 0; i < 6; i++) {
            const cx = 124 + i * 79;
            parts.push(`<rect x="${cx}" y="22" width="75" height="104" rx="5" fill="rgba(250,204,21,0.035)" stroke="#3a4254" stroke-width="1"/>`);
            // Sliding door gap to bottom corridor
            parts.push(`<line x1="${cx + 25}" y1="126" x2="${cx + 50}" y2="126" stroke="#171a21" stroke-width="3"/>`);
            const feats = [...baseFeats, 'compartment', 'table'];
            parts.push(svgSeat({ num: seatNum++, x: cx + 4, y: 28, w: 24, h: 28, facing: 'forward', pos: 'window', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x: cx + 4, y: 88, w: 24, h: 28, facing: 'forward', pos: 'aisle', features: feats }));
            parts.push(svgTable(cx + 31, 48, 13, 48));
            parts.push(svgSeat({ num: seatNum++, x: cx + 47, y: 28, w: 24, h: 28, facing: 'backward', pos: 'window', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x: cx + 47, y: 88, w: 24, h: 28, facing: 'backward', pos: 'aisle', features: feats }));
        }
    } else if (layout === 'relax_2plus1') {
        parts.push(svgFacilityBox(78, 22, 38, 52, [{ name: 'wc', color: '#94a3b8' }]));
        parts.push(svgFacilityBox(78, 122, 38, 42, [{ name: 'work', color: '#94a3b8' }]));
        if (car.zoneHighlight === 'quiet') {
            parts.push(svgCoolicon('volume_off', 584, 86, 14, '#c084fc'));
        } else if (car.zoneHighlight === 'first_2plus1' || car.classLevel === 1) {
            parts.push(svgCoolicon('tally_1', 584, 86, 14, '#facc15'));
        }
        const push2plus1Col = (x, facing, extraFeats = []) => {
            const feats = [...baseFeats, ...extraFeats];
            parts.push(svgSeat({ num: seatNum++, x, y: 24, w: 25, h: 24, facing, pos: 'window', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x, y: 52, w: 25, h: 24, facing, pos: 'aisle', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x, y: 128, w: 26, h: 30, facing, pos: 'solo', features: feats }));
        };
        const push2plus1Bay = (x) => {
            push2plus1Col(x, 'forward', ['table']);
            parts.push(svgTable(x + 27, 28, 13, 44));
            parts.push(svgTable(x + 27, 130, 13, 26));
            push2plus1Col(x + 42, 'backward', ['table']);
        };
        push2plus1Bay(126);
        push2plus1Col(206, 'forward');
        push2plus1Col(242, 'forward');
        push2plus1Col(278, 'forward');
        push2plus1Bay(316);
        push2plus1Col(398, 'backward');
        push2plus1Col(434, 'backward');
        push2plus1Bay(472);
        push2plus1Col(554, 'backward');
    } else if (layout === 'kupe_6') {
        parts.push(svgFacilityBox(78, 22, 38, 52, [{ name: 'wc', color: '#94a3b8' }]));
        parts.push(`<line x1="120" y1="128" x2="598" y2="128" stroke="#3a4254" stroke-width="1.5"/>`);
        for (let i = 0; i < 7; i++) {
            const cx = 122 + i * 68;
            const isKidsComp = car.zoneHighlight === 'kids' && i < 2;
            const isQuietComp = car.zoneHighlight === 'quiet';
            const fillTint = isKidsComp
                ? 'rgba(251,146,60,0.08)'
                : isQuietComp
                    ? 'rgba(192,132,252,0.07)'
                    : 'rgba(255,255,255,0.02)';
            parts.push(`<rect x="${cx}" y="22" width="65" height="106" rx="4" fill="${fillTint}" stroke="#3a4254" stroke-width="1"/>`);
            parts.push(`<line x1="${cx + 22}" y1="128" x2="${cx + 43}" y2="128" stroke="#171a21" stroke-width="3"/>`);
            const feats = [...baseFeats, 'compartment'];
            if (isKidsComp && !feats.includes('kids')) feats.push('kids');
            parts.push(svgSeat({ num: seatNum++, x: cx + 3, y: 26, w: 22, h: 26, facing: 'forward', pos: 'window', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x: cx + 3, y: 58, w: 22, h: 26, facing: 'forward', pos: 'middle', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x: cx + 3, y: 90, w: 22, h: 26, facing: 'forward', pos: 'aisle', features: feats }));
            parts.push(svgTable(cx + 28, 28, 9, 22));
            parts.push(svgSeat({ num: seatNum++, x: cx + 40, y: 26, w: 22, h: 26, facing: 'backward', pos: 'window', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x: cx + 40, y: 58, w: 22, h: 26, facing: 'backward', pos: 'middle', features: feats }));
            parts.push(svgSeat({ num: seatNum++, x: cx + 40, y: 90, w: 22, h: 26, facing: 'backward', pos: 'aisle', features: feats }));
            if (isKidsComp && i === 0) {
                parts.push(svgCoolicon('child_care', cx + 25, 138, 15, '#fb923c'));
            }
        }
        if (car.zoneHighlight === 'quiet') {
            parts.push(svgCoolicon('volume_off', 350, 138, 15, '#c084fc'));
        }
    } else if (layout === 'bike_accessible') {
        parts.push(svgFacilityBox(78, 22, 50, 54, [
            { name: 'wc', color: '#94a3b8' },
            { name: 'accessible', color: '#38bdf8' }
        ], '', '#38bdf8'));
        parts.push(svgFacilityBox(134, 22, 104, 54, [
            { name: 'pedal_bike', color: '#34d399' }
        ], '×6', '#34d399'));
        parts.push(svgFacilityBox(78, 114, 160, 50, [
            { name: 'accessible', color: '#38bdf8' }
        ], '×2', '#38bdf8', true));
        push2plus2TableBay(250);
        push2plus2Column(324, 'forward');
        push2plus2Column(356, 'forward');
        push2plus2Column(388, 'forward');
        push2plus2Column(420, 'backward');
        push2plus2Column(452, 'backward');
        push2plus2TableBay(486);
        push2plus2Column(562, 'backward');
    } else if (layout === 'bistro') {
        // Bistro kitchen + counter
        parts.push(svgFacilityBox(78, 22, 134, 54, [
            { name: 'restaurant', color: '#f59e0b' }
        ], '', '#f59e0b'));
        parts.push(`<line x1="84" y1="78" x2="206" y2="78" stroke="#f59e0b" stroke-width="2.5" stroke-linecap="round"/>`);
        // Standing bistro tables opposite counter
        parts.push(`<rect x="78" y="120" width="134" height="44" rx="6" fill="rgba(245,158,11,0.04)" stroke="#475569" stroke-width="1" stroke-dasharray="3 3"/>`);
        parts.push(`<circle cx="116" cy="142" r="10" fill="#252c38" stroke="#64748b" stroke-width="1"/>`);
        parts.push(`<circle cx="174" cy="142" r="10" fill="#252c38" stroke="#64748b" stroke-width="1"/>`);
        // 4 dining booths (4-seat top + 2-seat bottom)
        const bistroFeats = [...baseFeats, 'bistro', 'table'];
        for (let i = 0; i < 4; i++) {
            const bx = 224 + i * 82;
            parts.push(svgSeat({ num: seatNum++, x: bx, y: 24, w: 24, h: 24, facing: 'forward', pos: 'window', features: bistroFeats }));
            parts.push(svgSeat({ num: seatNum++, x: bx, y: 51, w: 24, h: 24, facing: 'forward', pos: 'aisle', features: bistroFeats }));
            parts.push(svgTable(bx + 26, 26, 18, 47));
            parts.push(svgSeat({ num: seatNum++, x: bx + 46, y: 24, w: 24, h: 24, facing: 'backward', pos: 'window', features: bistroFeats }));
            parts.push(svgSeat({ num: seatNum++, x: bx + 46, y: 51, w: 24, h: 24, facing: 'backward', pos: 'aisle', features: bistroFeats }));

            parts.push(svgSeat({ num: seatNum++, x: bx, y: 130, w: 24, h: 28, facing: 'forward', pos: 'solo', features: bistroFeats }));
            parts.push(svgTable(bx + 26, 132, 18, 24));
            parts.push(svgSeat({ num: seatNum++, x: bx + 46, y: 130, w: 24, h: 28, facing: 'backward', pos: 'solo', features: bistroFeats }));
        }
        parts.push(svgFacilityBox(558, 22, 40, 54, [{ name: 'wc', color: '#94a3b8' }]));
        parts.push(svgFacilityBox(558, 118, 40, 46, [{ name: 'work', color: '#94a3b8' }]));
    } else if (layout === 'dmu_845') {
        parts.push(svgFacilityBox(78, 22, 38, 52, [{ name: 'wc', color: '#94a3b8' }]));
        parts.push(svgFacilityBox(78, 118, 38, 46, [{ name: 'work', color: '#94a3b8' }]));
        push2plus2TableBay(126);
        push2plus2TableBay(200);
        push2plus2Column(274, 'forward');
        push2plus2Column(306, 'forward');
        push2plus2Column(338, 'forward');
        push2plus2Column(370, 'backward');
        push2plus2Column(402, 'backward');
        push2plus2TableBay(436);
        push2plus2TableBay(510);
    } else if (layout === 'dmu_945') {
        parts.push(svgFacilityBox(78, 22, 48, 54, [
            { name: 'wc', color: '#94a3b8' },
            { name: 'accessible', color: '#38bdf8' }
        ], '', '#38bdf8'));
        parts.push(svgFacilityBox(132, 22, 96, 54, [
            { name: 'pedal_bike', color: '#34d399' }
        ], '×4', '#34d399'));
        const multiIcons = [{ name: 'accessible', color: '#38bdf8' }];
        if (am.has('child_care')) multiIcons.push({ name: 'child_care', color: '#fb923c' });
        parts.push(svgFacilityBox(78, 114, 150, 50, multiIcons, '', '#38bdf8', true));
        push2plus2TableBay(242);
        push2plus2Column(316, 'forward');
        push2plus2Column(348, 'forward');
        push2plus2Column(380, 'backward');
        push2plus2Column(412, 'backward');
        push2plus2TableBay(446);
        const hasQuietEnd = am.has('volume_off') || car.zoneHighlight === 'quiet';
        if (hasQuietEnd) {
            parts.push(`<rect x="515" y="20" width="75" height="146" rx="6" fill="rgba(192,132,252,0.07)" stroke="rgba(192,132,252,0.35)" stroke-width="1"/>`);
            parts.push(svgCoolicon('volume_off', 545, 86, 14, '#c084fc'));
        }
        push2plus2TableBay(520, hasQuietEnd && !baseFeats.includes('quiet') ? ['quiet'] : []);
    } else {
        // Default: open_2plus2
        parts.push(svgFacilityBox(78, 22, 38, 52, [{ name: 'wc', color: '#94a3b8' }]));
        parts.push(svgFacilityBox(78, 118, 38, 46, [{ name: 'work', color: '#94a3b8' }]));
        if (car.zoneHighlight === 'quiet') {
            parts.push(svgCoolicon('volume_off', 580, 86, 14, '#c084fc'));
        } else if (car.zoneHighlight === 'kids') {
            parts.push(svgCoolicon('child_care', 580, 86, 14, '#fb923c'));
        }
        push2plus2TableBay(126);
        push2plus2Column(200, 'forward');
        push2plus2Column(232, 'forward');
        push2plus2Column(264, 'forward');
        push2plus2Column(296, 'forward');
        push2plus2TableBay(330);
        push2plus2Column(404, 'backward');
        push2plus2Column(436, 'backward');
        push2plus2Column(468, 'backward');
        push2plus2TableBay(502);
    }

    return `<svg class="comp-floorplan-svg" viewBox="0 0 680 186" role="img" aria-label="${escapeHtml(t('comp_car_label', { num: car.number }))}">${parts.join('')}</svg>`;
}

function renderZoneHighlightPill(zone) {
    if (!zone) return '';
    const map = {
        quiet: { icon: 'volume_off', key: 'comp_zone_quiet', cls: 'zone-quiet' },
        kids: { icon: 'child_care', key: 'comp_zone_kids', cls: 'zone-kids' },
        screen: { icon: 'router', key: 'comp_zone_screen', cls: 'zone-screen' },
        first_2plus1: { icon: 'tally_1', key: 'comp_zone_first', cls: 'zone-first' }
    };
    const info = map[zone];
    if (!info) return '';
    return `<span class="comp-zone-pill ${info.cls}">${ci(info.icon)}<span>${escapeHtml(t(info.key))}</span></span>`;
}

function formatSeatInspectorHtml(seatEl) {
    const num = seatEl.dataset.seat;
    const pos = seatEl.dataset.pos || 'window';
    if (pos === 'free' || pos === 'occupied') {
        const availTxt = pos === 'free'
            ? (currentLang === 'en' ? 'Available seat' : 'Volné sedadlo')
            : (currentLang === 'en' ? 'Occupied seat' : 'Obsazené sedadlo');
        const dirTxt = seatEl.dataset.facing === 'backward'
            ? (currentLang === 'en' ? 'Backward ←' : 'Proti směru ←')
            : (currentLang === 'en' ? 'Forward →' : 'Po směru →');
        const cls = seatEl.dataset.feats || '';
        const chips = [
            `<span class="comp-seat-badge">${escapeHtml(t('comp_seat_selected', { num }))}</span>`,
            `<span class="comp-seat-detail" style="color:${pos === 'free' ? '#4ade80' : '#94a3b8'}">${escapeHtml(availTxt)}</span>`,
            `<span class="comp-seat-detail">${escapeHtml(dirTxt)}</span>`
        ];
        if (cls) chips.push(`<span class="comp-seat-detail muted">${escapeHtml(cls)}</span>`);
        return chips.join('<span class="comp-seat-sep">•</span>');
    }
    const facing = seatEl.dataset.facing || 'forward';
    const feats = (seatEl.dataset.features || '').split(',').filter(Boolean);
    const facingKey = (facing === 'down' || facing === 'up')
        ? 'comp_facing_side'
        : (facing === 'forward' ? 'comp_facing_fwd' : 'comp_facing_bwd');
    const chips = [
        `<span class="comp-seat-badge">${escapeHtml(t('comp_seat_selected', { num }))}</span>`,
        `<span class="comp-seat-detail">${escapeHtml(t('comp_pos_' + pos))}</span>`,
        `<span class="comp-seat-detail">${escapeHtml(t(facingKey))}</span>`
    ];
    for (const f of feats) {
        const key = 'comp_feat_' + f;
        if (TRANSLATIONS[currentLang]?.[key] || TRANSLATIONS.cs[key]) {
            chips.push(`<span class="comp-seat-detail muted">${escapeHtml(t(key))}</span>`);
        }
    }
    return chips.join('<span class="comp-seat-sep">•</span>');
}

function renderInlineComposition(container, composition) {
    if (!container) return;
    if (!composition || !Array.isArray(composition.cars) || composition.cars.length === 0) {
        container.innerHTML = '';
        container.classList.add('hidden');
        return;
    }

    let selectedIdx = 0;

    const renderSelectedCarBody = () => {
        const car = composition.cars[selectedIdx] || composition.cars[0];
        const metaEl = container.querySelector('.comp-car-meta');
        const mapEl = container.querySelector('.comp-seatmap-scroll');
        const inspectorEl = container.querySelector('.comp-seat-inspector');
        if (!metaEl || !mapEl || !inspectorEl) return;

        metaEl.innerHTML = `
            <span class="comp-car-pill" style="--car-accent:${escapeHtml(car.accent || '#38BDF8')}">
                ${escapeHtml(t('comp_car_label', { num: car.number }))}
            </span>
            ${car.series ? `<span class="comp-meta-chip">${escapeHtml(car.series)}</span>` : ''}
            ${car.classLabel ? `<span class="comp-meta-chip strong">${escapeHtml(car.classLabel)}</span>` : ''}
            ${car.sector ? `<span class="comp-meta-chip">${escapeHtml(t('comp_sector', { sector: car.sector }))}</span>` : ''}
            ${car.seatCount ? `<span class="comp-meta-chip">${escapeHtml(t('comp_seats_count', { count: car.seatCount }))}</span>` : ''}
            ${renderZoneHighlightPill(car.zoneHighlight)}
        `;

        const hasRealPlan = (car.exactPlan && Array.isArray(car.exactPlan.seats) && car.exactPlan.seats.length > 0)
            || (car.layoutType || '').startsWith('metro_');
        if (!hasRealPlan) {
            mapEl.innerHTML = '';
            mapEl.style.display = 'none';
            inspectorEl.innerHTML = `<span class="comp-seat-hint">${ci('info')}<span>${escapeHtml(
                currentLang === 'en'
                    ? 'Seat map is not provided by the carrier for this coach.'
                    : 'Plánek sedadel pro tento vůz dopravce neposkytuje.'
            )}</span></span>`;
            return;
        }
        mapEl.style.display = '';
        mapEl.innerHTML = renderCarriageFloorplanSvg(car);
        inspectorEl.innerHTML = `<span class="comp-seat-hint">${ci('armchair')}<span>${escapeHtml(t('comp_seat_hint'))}</span></span>`;

        const selectSeat = seatEl => {
            mapEl.querySelectorAll('.seat-node.selected').forEach(el => el.classList.remove('selected'));
            seatEl.classList.add('selected');
            inspectorEl.innerHTML = formatSeatInspectorHtml(seatEl);
        };

        mapEl.querySelectorAll('.seat-node').forEach(seatEl => {
            seatEl.addEventListener('click', () => selectSeat(seatEl));
            seatEl.addEventListener('keydown', e => {
                if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    selectSeat(seatEl);
                }
            });
        });
    };

    const carsHtml = composition.cars.map((car, i) => {
        const amHtml = (car.amenities || []).map(a => {
            const titleKey = 'comp_am_' + a;
            const title = (TRANSLATIONS[currentLang]?.[titleKey] || TRANSLATIONS.cs[titleKey]) ? t(titleKey) : a;
            return ci(a, 'comp-am-icon', title);
        }).join('');
        return `
            <button type="button" class="comp-car-btn${i === selectedIdx ? ' active' : ''}" data-car-idx="${i}" style="--car-accent:${escapeHtml(car.accent || '#38BDF8')}" aria-pressed="${i === selectedIdx ? 'true' : 'false'}">
                <span class="comp-car-accent-bar"></span>
                <span class="comp-car-top">
                    <span class="comp-car-num">${escapeHtml(car.number)}</span>
                    ${car.sector ? `<span class="comp-car-sector">${escapeHtml(car.sector)}</span>` : ''}
                </span>
                <span class="comp-car-class">${escapeHtml(car.classLabel || '')}</span>
                <span class="comp-car-amenities">${amHtml}</span>
            </button>
        `;
    }).join('');

    const locoHtml = composition.hasLocomotive ? `
        <div class="comp-loco-nose" title="${escapeHtml(t('comp_loco', { label: composition.locomotiveLabel || '' }))}">
            <span class="comp-loco-label">${escapeHtml(composition.locomotiveLabel || '')}</span>
            <span class="comp-loco-arrow" aria-hidden="true">→</span>
        </div>
    ` : '';

    const dirHtml = composition.direction
        ? `<span class="comp-direction">→ ${escapeHtml(composition.direction)}</span>`
        : '';
    const estHtml = composition.isEstimated
        ? `<span class="comp-est-badge">${escapeHtml(t('comp_estimated'))}</span>`
        : '';

    container.innerHTML = `
        <div class="comp-card">
            <div class="comp-header">
                <div class="comp-title-wrap">
                    ${ci('train', 'comp-title-icon')}
                    <span class="comp-unit-name">${escapeHtml(composition.unitName || t('comp_title'))}</span>
                    ${dirHtml}
                </div>
                ${estHtml}
            </div>
            <div class="comp-consist-bar" role="group" aria-label="${escapeHtml(t('comp_title'))}">
                ${carsHtml}
                ${locoHtml}
            </div>
            <div class="comp-car-meta"></div>
            <div class="comp-seatmap-scroll"></div>
            <div class="comp-seat-inspector" aria-live="polite"></div>
        </div>
    `;
    container.classList.remove('hidden');

    container.querySelectorAll('.comp-car-btn').forEach(btn => {
        btn.addEventListener('click', () => {
            selectedIdx = Number(btn.dataset.carIdx);
            container.querySelectorAll('.comp-car-btn').forEach((b, idx) => {
                const isAct = idx === selectedIdx;
                b.classList.toggle('active', isAct);
                b.setAttribute('aria-pressed', isAct ? 'true' : 'false');
            });
            renderSelectedCarBody();
        });
    });

    renderSelectedCarBody();
}

function renderCustomVehicleLayout(container, layout, trip, initialDeck = 0) {
    if (!container) return;
    if (!layout || !Array.isArray(layout.cells) || layout.cells.length === 0) {
        container.innerHTML = '';
        container.classList.add('hidden');
        return;
    }

    const cols = Math.max(3, Math.min(12, Number(layout.cols) || 5));
    const rows = Math.max(4, Math.min(30, Number(layout.rows) || 12));
    const isDoubleDecker = Number(layout.decks) === 2 || layout.cells.some(c => Number(c.deck) === 1);
    const activeDeck = isDoubleDecker ? (initialDeck === 1 ? 1 : 0) : 0;

    const SEAT_TYPES = new Set(['seat', 'priority_seat', 'fold_seat']);
    const MERGEABLE_TYPES = new Set(['wc', 'bike', 'wheelchair', 'stroller', 'luggage', 'bistro', 'stairs', 'table', 'wall', 'driver']);
    const cellMap = new Map();
    const edgeDoorRows = new Set(); // "left:r" | "right:r"
    let totalSeats = 0;
    const deckSeats = [0, 0];

    if (activeDeck === 0) {
        for (const d of (layout.doors || [])) {
            const side = d.side === 'left' ? 'left' : 'right';
            const span = Math.max(1, Number(d.span) || 1);
            for (let i = 0; i < span; i++) {
                const r = Number(d.row) + i;
                if (r >= 0 && r < rows) edgeDoorRows.add(`${side}:${r}`);
            }
        }
    }

    for (const c of layout.cells) {
        const cDeck = Number(c.deck) === 1 ? 1 : 0;
        if (c.x >= 0 && c.x < cols && c.y >= 0 && c.y < rows) {
            if (c.type === 'door') {
                if (activeDeck === 0 && cDeck === 0) {
                    const side = c.x === 0 ? 'left' : 'right';
                    edgeDoorRows.add(`${side}:${c.y}`);
                }
                continue;
            }
            if (SEAT_TYPES.has(c.type)) {
                totalSeats++;
                deckSeats[cDeck]++;
            }
            if (cDeck === activeDeck) {
                cellMap.set(`${c.x},${c.y}`, c);
            }
        }
    }

    const jointsSet = new Set(
        (layout.joints || [])
            .map(Number)
            .filter(r => Number.isInteger(r) && r >= 0 && r < rows - 1)
    );

    const sections = [];
    let curStart = 0;
    for (let y = 0; y < rows; y++) {
        if (y < rows - 1 && jointsSet.has(y)) {
            sections.push({ start: curStart, end: y });
            curStart = y + 1;
        }
    }
    sections.push({ start: curStart, end: rows - 1 });

    // Horizontal train-style SVG geometry (front facing RIGHT →, rear on LEFT)
    const STEP = 30;
    const CELL = 25;
    const PAD_X = 12;
    const PAD_Y = 10;
    const BELLOWS_W = 14;
    const MARGIN_X = 14;
    const MARGIN_Y = 16;

    const hullH = PAD_Y * 2 + cols * STEP - (STEP - CELL);
    const yTop = MARGIN_Y;
    const yBot = yTop + hullH;

    const orderedSections = [...sections].reverse();
    const secLayouts = [];
    let curX = MARGIN_X;
    for (let i = 0; i < orderedSections.length; i++) {
        const sec = orderedSections[i];
        const rowCount = sec.end - sec.start + 1;
        const secW = PAD_X * 2 + rowCount * STEP - (STEP - CELL);
        secLayouts.push({
            ...sec,
            x: curX,
            w: secW,
            isRear: i === 0,
            isFront: i === orderedSections.length - 1
        });
        curX += secW + (i < orderedSections.length - 1 ? BELLOWS_W : 0);
    }
    const svgW = curX + MARGIN_X;
    const svgH = yBot + MARGIN_Y;

    const rt = trip?.routeType;
    let vehicleIcon = 'bus';
    if (rt === 0 || (rt >= 900 && rt <= 999)) vehicleIcon = 'tram';
    else if (rt === 1 || rt === 401) vehicleIcon = 'subway';
    else if (rt === 2 || (rt >= 100 && rt <= 199)) vehicleIcon = 'train';

    // OpenBlue Spectrum facility palette
    const facilityMeta = {
        wheelchair: { icon: 'wheelchair', color: '#008CFF', label: currentLang === 'en' ? 'Wheelchair' : 'Vozík' },
        stroller:   { icon: 'baby',       color: '#FF0088', label: currentLang === 'en' ? 'Stroller' : 'Kočárek' },
        bike:       { icon: 'bike',       color: '#00FF66', label: currentLang === 'en' ? 'Bikes' : 'Kola' },
        wc:         { icon: 'toilet',     color: '#BB00FF', label: 'WC' },
        bistro:     { icon: 'utensils',   color: '#FFD000', label: 'Bistro' },
        luggage:    { icon: 'briefcase',  color: '#FF5514', label: currentLang === 'en' ? 'Luggage' : 'Zavazadla' }
    };

    const parts = [];
    const accent = activeDeck === 1 ? '#FF5514' : '#0044FF';

    // 1. Gangway bellows connectors between articulated sections
    for (let i = 0; i < secLayouts.length - 1; i++) {
        const leftSec = secLayouts[i];
        const bx = leftSec.x + leftSec.w;
        const by = yTop + hullH * 0.22;
        const bh = hullH * 0.56;
        parts.push(`
            <g class="bus-svg-bellows">
                <rect x="${bx - 1}" y="${by}" width="${BELLOWS_W + 2}" height="${bh}" rx="2" fill="#252932" stroke="#3f4554" stroke-width="1"/>
                <line x1="${bx + 4}" y1="${by + 2}" x2="${bx + 4}" y2="${by + bh - 2}" stroke="#171a21" stroke-width="1.5"/>
                <line x1="${bx + BELLOWS_W - 4}" y1="${by + 2}" x2="${bx + BELLOWS_W - 4}" y2="${by + bh - 2}" stroke="#171a21" stroke-width="1.5"/>
            </g>
        `);
    }

    const pushWallWithDoors = (sec, side, yWall, rStart, rEnd) => {
        const isTop = side === 'left';
        const x1 = sec.x + rStart;
        const x2 = sec.x + sec.w - rEnd;

        const doorSpans = [];
        let r = sec.end;
        while (r >= sec.start) {
            if (edgeDoorRows.has(`${side}:${r}`)) {
                const startR = r;
                while (r - 1 >= sec.start && edgeDoorRows.has(`${side}:${r - 1}`)) r--;
                const endR = r;
                const dx1 = sec.x + PAD_X + (sec.end - startR) * STEP - 2;
                const dx2 = sec.x + PAD_X + (sec.end - endR) * STEP + CELL + 2;
                doorSpans.push({ dx1: Math.max(x1, dx1), dx2: Math.min(x2, dx2) });
            }
            r--;
        }

        let segStart = x1;
        for (const d of doorSpans) {
            if (d.dx1 > segStart) {
                parts.push(`<line x1="${segStart}" y1="${yWall}" x2="${d.dx1}" y2="${yWall}" stroke="#475063" stroke-width="2"/>`);
            }
            const tintY = isTop ? (yTop + 2) : (yBot - 22);
            parts.push(`<rect x="${d.dx1}" y="${tintY}" width="${d.dx2 - d.dx1}" height="20" rx="3" fill="rgba(0,68,255,0.14)"/>`);
            parts.push(`<line x1="${d.dx1}" y1="${yWall}" x2="${d.dx2}" y2="${yWall}" stroke="#008CFF" stroke-width="2.4" stroke-dasharray="4 3"/>`);
            const midX = (d.dx1 + d.dx2) / 2;
            const arrowY = isTop ? (yWall - 4) : (yWall + 12);
            parts.push(`<text x="${midX}" y="${arrowY}" text-anchor="middle" fill="#008CFF" font-size="11" font-weight="700">${isTop ? '▾' : '▴'}</text>`);
            segStart = d.dx2;
        }
        if (segStart < x2) {
            parts.push(`<line x1="${segStart}" y1="${yWall}" x2="${x2}" y2="${yWall}" stroke="#475063" stroke-width="2"/>`);
        }
    };

    // Smart greedy maximal-rectangle merger for facilities/stairs/tables/walls inside a section
    const extractMergedRects = sec => {
        const visited = new Set();
        const rects = [];
        for (let r = sec.start; r <= sec.end; r++) {
            for (let col = 0; col < cols; col++) {
                const k = `${col},${r}`;
                if (visited.has(k)) continue;
                const cell = cellMap.get(k);
                if (!cell || !MERGEABLE_TYPES.has(cell.type)) continue;
                const type = cell.type;
                // Expand across cols first, then across rows while all cells match type
                let maxCol = col;
                while (maxCol + 1 < cols && !visited.has(`${maxCol + 1},${r}`) && cellMap.get(`${maxCol + 1},${r}`)?.type === type) {
                    maxCol++;
                }
                let maxRow = r;
                outer: while (maxRow + 1 <= sec.end) {
                    for (let c2 = col; c2 <= maxCol; c2++) {
                        if (visited.has(`${c2},${maxRow + 1}`) || cellMap.get(`${c2},${maxRow + 1}`)?.type !== type) {
                            break outer;
                        }
                    }
                    maxRow++;
                }
                for (let r2 = r; r2 <= maxRow; r2++) {
                    for (let c2 = col; c2 <= maxCol; c2++) {
                        visited.add(`${c2},${r2}`);
                    }
                }
                rects.push({ type, col1: col, col2: maxCol, row1: r, row2: maxRow, rotation: cell.rotation || 0 });
            }
        }
        return rects;
    };

    // 2. Render each section hull, walls, doors, merged smart rooms/stairs/tables, and seats
    for (const sec of secLayouts) {
        const rL = sec.isRear ? 12 : 8;
        const rR = sec.isFront ? 18 : 8;
        const x0 = sec.x;
        const x1 = sec.x + sec.w;

        const floorPath = `M ${x0 + rL} ${yTop} L ${x1 - rR} ${yTop} Q ${x1} ${yTop} ${x1} ${yTop + rR} L ${x1} ${yBot - rR} Q ${x1} ${yBot} ${x1 - rR} ${yBot} L ${x0 + rL} ${yBot} Q ${x0} ${yBot} ${x0} ${yBot - rL} L ${x0} ${yTop + rL} Q ${x0} ${yTop} ${x0 + rL} ${yTop} Z`;
        parts.push(`<path d="${floorPath}" fill="#161619"/>`);

        // Subtle aisle guide strip down the middle (train-like floorplan polish)
        const aisleCol = Math.floor(cols / 2);
        const aisleY = yTop + PAD_Y + aisleCol * STEP;
        parts.push(`<rect x="${x0 + 10}" y="${aisleY}" width="${sec.w - 20}" height="${CELL}" rx="4" fill="rgba(255,255,255,0.02)"/>`);

        // Accent stripes along top/bottom cabin edges
        parts.push(`<line x1="${x0 + rL + 2}" y1="${yTop + 2}" x2="${x1 - rR - 2}" y2="${yTop + 2}" stroke="${accent}" stroke-width="2.2" stroke-opacity="0.75"/>`);
        parts.push(`<line x1="${x0 + rL + 2}" y1="${yBot - 2}" x2="${x1 - rR - 2}" y2="${yBot - 2}" stroke="${accent}" stroke-width="2.2" stroke-opacity="0.75"/>`);

        // Left & right end caps
        parts.push(`<path d="M ${x0 + rL} ${yTop} Q ${x0} ${yTop} ${x0} ${yTop + rL} L ${x0} ${yBot - rL} Q ${x0} ${yBot} ${x0 + rL} ${yBot}" fill="none" stroke="#475063" stroke-width="2"/>`);
        parts.push(`<path d="M ${x1 - rR} ${yTop} Q ${x1} ${yTop} ${x1} ${yTop + rR} L ${x1} ${yBot - rR} Q ${x1} ${yBot} ${x1 - rR} ${yBot}" fill="none" stroke="#475063" stroke-width="2"/>`);

        // Front panoramic windshield arc on front section
        if (sec.isFront) {
            parts.push(`<path d="M ${x1 - 4} ${yTop + 14} Q ${x1 + 2} ${yTop + hullH / 2} ${x1 - 4} ${yBot - 14}" fill="none" stroke="${accent}" stroke-width="2" stroke-opacity="0.5"/>`);
            parts.push(`<text x="${x1 - 8}" y="${yTop + hullH / 2 + 4}" text-anchor="middle" fill="${accent}" fill-opacity="0.65" font-size="11" font-weight="700">→</text>`);
        }

        pushWallWithDoors(sec, 'left', yTop, rL, rR);
        pushWallWithDoors(sec, 'right', yBot, rL, rR);

        // 2a. Render smart merged zones (stairs, walls, tables, WC, bistro, bike, wheelchair, stroller, luggage)
        const mergedRects = extractMergedRects(sec);
        for (const m of mergedRects) {
            // Note: row2 is further LEFT, row1 is further RIGHT
            const rx = sec.x + PAD_X + (sec.end - m.row2) * STEP;
            const rw = (m.row2 - m.row1) * STEP + CELL;
            const ry = yTop + PAD_Y + m.col1 * STEP;
            const rh = (m.col2 - m.col1) * STEP + CELL;

            if (m.type === 'wall') {
                // Sleek architectural bulkhead partition (thin along narrow axis!)
                if (m.row1 === m.row2 && m.col2 > m.col1) {
                    const bx = rx + (CELL - 6) / 2;
                    parts.push(`<rect x="${bx}" y="${ry}" width="6" height="${rh}" rx="2" fill="#3a4152" stroke="#64748b" stroke-width="1"/>`);
                } else if (m.col1 === m.col2 && m.row2 > m.row1) {
                    const by = ry + (CELL - 6) / 2;
                    parts.push(`<rect x="${rx}" y="${by}" width="${rw}" height="6" rx="2" fill="#3a4152" stroke="#64748b" stroke-width="1"/>`);
                } else {
                    parts.push(`<rect x="${rx + 2}" y="${ry + 2}" width="${rw - 4}" height="${rh - 4}" rx="3" fill="#2c3342" stroke="#525d73" stroke-width="1"/>`);
                }
            } else if (m.type === 'table') {
                // Train-grade bevelled table spanning across merged cells
                const horizSpan = m.row2 > m.row1;
                const tw = horizSpan ? rw - 4 : Math.min(12, rw - 6);
                const th = horizSpan ? Math.min(12, rh - 6) : rh - 4;
                parts.push(svgTable(rx + (rw - tw) / 2, ry + (rh - th) / 2, tw, th));
            } else if (m.type === 'stairs') {
                // Architectural staircase with parallel step treads + directional deck-switch button!
                const stairsColor = '#FF5514';
                const stepLines = [];
                if (rw >= rh) {
                    const count = Math.max(4, Math.floor((rw - 8) / 5));
                    for (let s = 1; s < count; s++) {
                        const sx = rx + 4 + (s * (rw - 8)) / count;
                        stepLines.push(`<line x1="${sx}" y1="${ry + 3}" x2="${sx}" y2="${ry + rh - 3}" stroke="${stairsColor}" stroke-width="1.2" stroke-opacity="0.65"/>`);
                    }
                } else {
                    const count = Math.max(4, Math.floor((rh - 8) / 5));
                    for (let s = 1; s < count; s++) {
                        const sy = ry + 4 + (s * (rh - 8)) / count;
                        stepLines.push(`<line x1="${rx + 3}" y1="${sy}" x2="${rx + rw - 3}" y2="${sy}" stroke="${stairsColor}" stroke-width="1.2" stroke-opacity="0.65"/>`);
                    }
                }
                const targetDeck = activeDeck === 0 ? 1 : 0;
                const arrowLbl = activeDeck === 0 ? '↑ 2F' : '↓ 1F';
                const clickableCls = isDoubleDecker ? ' cl-stairs-jump' : '';
                parts.push(`
                    <g class="svg-facility${clickableCls}" ${isDoubleDecker ? `data-target-deck="${targetDeck}" role="button" tabindex="0"` : ''}>
                        <rect x="${rx}" y="${ry}" width="${rw}" height="${rh}" rx="5" fill="rgba(255,85,20,0.16)" stroke="${stairsColor}" stroke-width="1.4"/>
                        ${stepLines.join('')}
                        <rect x="${rx + rw / 2 - 14}" y="${ry + rh / 2 - 7}" width="28" height="14" rx="3" fill="#101012" fill-opacity="0.88" stroke="${stairsColor}" stroke-width="0.9"/>
                        <text x="${rx + rw / 2}" y="${ry + rh / 2 + 3.5}" text-anchor="middle" fill="#FF7A45" font-size="8.5" font-weight="800">${arrowLbl}</text>
                    </g>
                `);
            } else if (m.type === 'driver') {
                const cx = rx + rw / 2;
                const showLbl = rw >= 46 || rh >= 46;
                const cy = showLbl ? (ry + rh / 2 - 5) : (ry + rh / 2);
                const rWheel = (rw >= 46 && rh >= 46) ? 8 : 6.5;
                const dLbl = currentLang === 'en' ? 'Driver' : 'Řidič';
                parts.push(`
                    <g class="svg-facility">
                        <rect x="${rx}" y="${ry}" width="${rw}" height="${rh}" rx="5" fill="#1f2430" stroke="#5c8dff" stroke-width="1.2"/>
                        <circle cx="${cx}" cy="${cy}" r="${rWheel}" fill="none" stroke="#f3f3f5" stroke-width="1.6"/>
                        <circle cx="${cx}" cy="${cy}" r="1.6" fill="#f3f3f5"/>
                        <line x1="${cx - rWheel + 0.5}" y1="${cy}" x2="${cx + rWheel - 0.5}" y2="${cy}" stroke="#f3f3f5" stroke-width="1.4"/>
                        ${showLbl ? `<text x="${cx}" y="${ry + rh / 2 + 12}" text-anchor="middle" fill="#a9a9b3" font-size="8.5" font-weight="700">${escapeHtml(dLbl)}</text>` : ''}
                    </g>
                `);
            } else {
                // Merged architectural compartment (WC, Bistro, Bikes, Wheelchair, Stroller, Luggage)
                const fm = facilityMeta[m.type] || { icon: 'hexagon', color: '#94a3b8', label: '' };
                const showLabel = (rw >= 46 || rh >= 46) && fm.label;
                const iconSize = (rw >= 46 && rh >= 46) ? 18 : 14;
                const iconY = showLabel ? (ry + rh / 2 - iconSize / 2 - 5) : (ry + (rh - iconSize) / 2);
                parts.push(`
                    <g class="svg-facility">
                        <rect x="${rx}" y="${ry}" width="${rw}" height="${rh}" rx="5" fill="${fm.color}1C" stroke="${fm.color}" stroke-width="1.2" stroke-opacity="0.8"/>
                        ${svgCoolicon(fm.icon, rx + (rw - iconSize) / 2, iconY, iconSize, fm.color)}
                        ${showLabel ? `<text x="${rx + rw / 2}" y="${ry + rh / 2 + 12}" text-anchor="middle" fill="${fm.color}" font-size="8.5" font-weight="700">${escapeHtml(fm.label)}</text>` : ''}
                    </g>
                `);
            }
        }

        // 2b. Render individual seats & driver cab
        for (let r = sec.start; r <= sec.end; r++) {
            const cx = sec.x + PAD_X + (sec.end - r) * STEP;
            for (let col = 0; col < cols; col++) {
                const cell = cellMap.get(`${col},${r}`);
                if (!cell || MERGEABLE_TYPES.has(cell.type)) continue;
                const cy = yTop + PAD_Y + col * STEP;
                const origRot = ((Number(cell.rotation) || 0) % 360 + 360) % 360;
                const hRot = (origRot + 90) % 360;

                if (SEAT_TYPES.has(cell.type)) {
                    const mod = cell.type === 'priority_seat' ? ' priority' : (cell.type === 'fold_seat' ? ' fold' : '');
                    const lbl = cell.label ? escapeHtml(cell.label) : '';
                    let backRect = '';
                    let textDx = 0;
                    let textDy = 0;
                    if (hRot === 90) {
                        backRect = `<rect class="seat-backrest" x="${cx}" y="${cy + 2}" width="4" height="${CELL - 4}" rx="2"/>`;
                        textDx = 1.5;
                    } else if (hRot === 270) {
                        backRect = `<rect class="seat-backrest" x="${cx + CELL - 4}" y="${cy + 2}" width="4" height="${CELL - 4}" rx="2"/>`;
                        textDx = -1.5;
                    } else if (hRot === 180) {
                        backRect = `<rect class="seat-backrest" x="${cx + 2}" y="${cy}" width="${CELL - 4}" height="4" rx="2"/>`;
                        textDy = 1.5;
                    } else {
                        backRect = `<rect class="seat-backrest" x="${cx + 2}" y="${cy + CELL - 4}" width="${CELL - 4}" height="4" rx="2"/>`;
                        textDy = -1.5;
                    }
                    parts.push(`
                        <g class="seat-node cl-svg-seat${mod}" tabindex="0" role="button" data-rot="${origRot}" data-type="${escapeHtml(cell.type)}" data-label="${lbl}" data-x="${col}" data-cols="${cols}" aria-label="${escapeHtml(cell.label ? t('comp_seat_selected', { num: cell.label }) : t('cl_seat_generic'))}">
                            <rect class="seat-cushion" x="${cx}" y="${cy}" width="${CELL}" height="${CELL}" rx="4"/>
                            ${backRect}
                            ${lbl ? `<text class="seat-num" x="${cx + CELL / 2 + textDx}" y="${cy + CELL / 2 + 3.5 + textDy}" text-anchor="middle">${lbl}</text>` : ''}
                        </g>
                    `);
                } else if (cell.type === 'driver') {
                    parts.push(`
                        <g class="svg-facility">
                            <rect x="${cx}" y="${cy}" width="${CELL}" height="${CELL}" rx="5" fill="#1f2430" stroke="#5c8dff" stroke-width="1.2"/>
                            <circle cx="${cx + CELL / 2}" cy="${cy + CELL / 2}" r="6.5" fill="none" stroke="#f3f3f5" stroke-width="1.6"/>
                            <circle cx="${cx + CELL / 2}" cy="${cy + CELL / 2}" r="1.6" fill="#f3f3f5"/>
                            <line x1="${cx + CELL / 2 - 6}" y1="${cy + CELL / 2}" x2="${cx + CELL / 2 + 6}" y2="${cy + CELL / 2}" stroke="#f3f3f5" stroke-width="1.4"/>
                        </g>
                    `);
                }
            }
        }
    }

    const svgHtml = `<svg class="comp-floorplan-svg cl-floorplan-svg" viewBox="0 0 ${svgW} ${svgH}" style="max-width:${Math.max(420, svgW * 1.15)}px;min-width:${Math.min(520, svgW)}px" role="img" aria-label="${escapeHtml(layout.name || t('cl_title'))}">${parts.join('')}</svg>`;

    const deckSwitcherHtml = isDoubleDecker ? `
        <div class="cl-deck-switcher" role="tablist">
            <button type="button" class="cl-deck-btn${activeDeck === 0 ? ' active' : ''}" data-deck="0" role="tab" aria-selected="${activeDeck === 0}">
                ${escapeHtml(currentLang === 'en' ? `Lower deck (${deckSeats[0]})` : `1. patro / Dolní (${deckSeats[0]})`)}
            </button>
            <button type="button" class="cl-deck-btn${activeDeck === 1 ? ' active' : ''}" data-deck="1" role="tab" aria-selected="${activeDeck === 1}">
                ${escapeHtml(currentLang === 'en' ? `Upper deck (${deckSeats[1]})` : `2. patro / Horní (${deckSeats[1]})`)}
            </button>
        </div>
    ` : '';

    container.innerHTML = `
        <div class="comp-card custom-layout-card">
            <div class="comp-header">
                <div class="comp-title-wrap">
                    ${ci(vehicleIcon, 'comp-title-icon')}
                    <span class="comp-unit-name">${escapeHtml(layout.name || t('cl_title'))}</span>
                    ${totalSeats > 0 ? `<span class="comp-meta-chip">${escapeHtml(t('comp_seats_count', { count: totalSeats }))}</span>` : ''}
                    ${isDoubleDecker ? `<span class="comp-meta-chip cl-dd-badge">${escapeHtml(currentLang === 'en' ? '2 decks' : '2 patra')}</span>` : ''}
                </div>
                <span class="comp-est-badge">${escapeHtml(t('cl_title'))}</span>
            </div>
            ${deckSwitcherHtml}
            <div class="comp-seatmap-scroll">
                ${svgHtml}
            </div>
            <div class="comp-seat-inspector" aria-live="polite">
                <span class="comp-seat-hint">${ci('armchair')}<span>${escapeHtml(t('comp_seat_hint'))}</span></span>
            </div>
        </div>
    `;
    container.classList.remove('hidden');

    if (isDoubleDecker) {
        container.querySelectorAll('.cl-deck-btn').forEach(btn => {
            btn.addEventListener('click', () => {
                renderCustomVehicleLayout(container, layout, trip, Number(btn.dataset.deck));
            });
        });
        container.querySelectorAll('.cl-stairs-jump').forEach(el => {
            const jump = () => renderCustomVehicleLayout(container, layout, trip, Number(el.dataset.targetDeck));
            el.addEventListener('click', jump);
            el.addEventListener('keydown', e => {
                if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); jump(); }
            });
        });
    }

    const inspectorEl = container.querySelector('.comp-seat-inspector');
    const formatCustomSeatInspector = seatEl => {
        const lbl = seatEl.dataset.label;
        const type = seatEl.dataset.type;
        const rot = Number(seatEl.dataset.rot) || 0;
        const x = Number(seatEl.dataset.x);
        const totalCols = Number(seatEl.dataset.cols) || cols;

        const badgeText = lbl ? t('comp_seat_selected', { num: lbl }) : t('cl_seat_generic');
        const typeKey = type === 'priority_seat' ? 'cl_seat_priority'
            : (type === 'fold_seat' ? 'cl_seat_fold' : 'cl_seat_standard');
        const posKey = (x === 0 || x === totalCols - 1) ? 'comp_pos_window' : 'comp_pos_aisle';
        const rotKey = rot === 0 ? 'comp_facing_fwd'
            : (rot === 180 ? 'comp_facing_bwd' : (rot === 90 ? 'cl_facing_right' : 'cl_facing_left'));

        return [
            `<span class="comp-seat-badge">${escapeHtml(badgeText)}</span>`,
            `<span class="comp-seat-detail">${escapeHtml(t(typeKey))}</span>`,
            `<span class="comp-seat-detail">${escapeHtml(t(posKey))}</span>`,
            `<span class="comp-seat-detail muted">${escapeHtml(t(rotKey))}</span>`
        ].join('<span class="comp-seat-sep">•</span>');
    };

    const selectSeat = seatEl => {
        container.querySelectorAll('.cl-svg-seat.selected').forEach(el => el.classList.remove('selected'));
        seatEl.classList.add('selected');
        if (inspectorEl) inspectorEl.innerHTML = formatCustomSeatInspector(seatEl);
    };

    container.querySelectorAll('.cl-svg-seat').forEach(seatEl => {
        seatEl.addEventListener('click', () => selectSeat(seatEl));
        seatEl.addEventListener('keydown', e => {
            if (e.key === 'Enter' || e.key === ' ') {
                e.preventDefault();
                selectSeat(seatEl);
            }
        });
    });
}

function renderTripInfoRows(trip, extra) {
    activeTripInfoTrip = trip;
    activeTripInfoExtra = extra;
    tripInfoBody.innerHTML = buildTripInfoRowsHtml(trip, extra);
}

async function openTripInfoModal(trip) {
    const badge = formatTripBadge(trip);
    setCi(tripInfoIcon, badge.icon);
    const metroColor = getPragueMetroColor(trip);
    if (tripInfoIcon) tripInfoIcon.style.color = metroColor || '';
    tripInfoLabel.textContent = badge.label;
    tripInfoDirection.textContent = trip.headsign ? t('towards', { headsign: trip.headsign }) : '';

    const isRail = trip.routeType === 2 || (trip.routeType >= 100 && trip.routeType <= 199);
    const cacheKey = `${selectedCountry}:${trip.tripId}`;
    const cached = tripInfoCache.get(cacheKey);

    renderTripInfoRows(trip, cached || (isRail ? { loading: true } : null));
    tripInfoModal.classList.remove('hidden');

    if (!cached && trip.tripId != null) {
        const info = await fetchTripInfo(trip.tripId);
        if (!tripInfoModal.classList.contains('hidden')) {
            renderTripInfoRows(trip, info);
        }
    }
}

function closeTripInfoModal() {
    tripInfoModal.classList.add('hidden');
}

tripInfoBackdrop.addEventListener('click', closeTripInfoModal);
tripInfoCloseBtn.addEventListener('click', closeTripInfoModal);

mapBackdrop.addEventListener('click', closeMapModal);
mapCloseBtn.addEventListener('click', closeMapModal);
document.addEventListener('keydown', e => {
    if (e.key === 'Escape') {
        if (!mapModal.classList.contains('hidden')) closeMapModal();
        if (!pricingModal.classList.contains('hidden')) closePricingModal();
        if (!tripInfoModal.classList.contains('hidden')) closeTripInfoModal();
    }
});

let lastHealthData = null;
let lastHealthOffline = false;

function renderHealthStatus() {
    if (lastHealthData) {
        const locale = currentLang === 'en' ? 'en-US' : 'cs-CZ';
        timetableStatusText.textContent = t('data_status', {
            date: lastHealthData.baseDate,
            count: Number(lastHealthData.connections).toLocaleString(locale)
        });
    } else if (lastHealthOffline) {
        timetableStatusText.textContent = t('offline');
    } else {
        timetableStatusText.textContent = t('loading_data');
    }
}

async function loadHealth() {
    try {
        const res = await fetch('/api/health');
        if (!res.ok) throw new Error();
        lastHealthData = await res.json();
        lastHealthOffline = false;
        renderHealthStatus();
    } catch {
        lastHealthData = null;
        lastHealthOffline = true;
        renderHealthStatus();
    }
}

function applyLanguage() {
    document.documentElement.lang = currentLang;

    document.querySelectorAll('[data-i18n]').forEach(el => {
        el.textContent = t(el.dataset.i18n);
    });
    document.querySelectorAll('[data-i18n-placeholder]').forEach(el => {
        el.placeholder = t(el.dataset.i18nPlaceholder);
    });
    document.querySelectorAll('[data-i18n-title]').forEach(el => {
        el.title = t(el.dataset.i18nTitle);
    });
    document.querySelectorAll('[data-i18n-aria-label]').forEach(el => {
        el.setAttribute('aria-label', t(el.dataset.i18nAriaLabel));
    });

    const langBtn = document.getElementById('lang-btn');
    const langBtnLabel = document.getElementById('lang-btn-label');
    if (langBtnLabel) langBtnLabel.textContent = currentLang === 'en' ? 'EN' : 'CZ';
    if (langBtn) {
        langBtn.title = t('switch_lang_title');
        langBtn.setAttribute('aria-label', t('switch_lang_aria'));
    }

    refreshCountryUi();
    renderQuickPlaces();
    updatePinButtonState();
    renderViaChips();
    renderHealthStatus();

    if (currentSearchState) {
        renderResults(currentSearchState);
    }
    if (activePricingJourney && activePricingData && !pricingModal.classList.contains('hidden')) {
        const age = getAgeProfile();
        pricingModalTitle.textContent = t('fares_modal_title', { origin: activePricingData.origin.name, target: activePricingData.target.name });
        pricingModalSubtitle.textContent = `${activePricingJourney.departureTime} – ${activePricingJourney.arrivalTime} (${formatDuration(activePricingJourney.durationMinutes)}) • ${age.label}`;
        renderPricingModalContent(activePricingJourney);
    }
    if (activeTripInfoTrip && !tripInfoModal.classList.contains('hidden')) {
        const badge = formatTripBadge(activeTripInfoTrip);
        tripInfoLabel.textContent = badge.label;
        tripInfoDirection.textContent = activeTripInfoTrip.headsign ? t('towards', { headsign: activeTripInfoTrip.headsign }) : '';
        renderTripInfoRows(activeTripInfoTrip, activeTripInfoExtra);
    }
    if (activeMapJourney && activeMapData && !mapModal.classList.contains('hidden')) {
        openJourneyMap(activeMapData, activeMapJourney);
    }
    if (window.OpenTransitPlanner) {
        window.OpenTransitPlanner.refresh();
    }
}

function initLanguageToggle() {
    const langBtn = document.getElementById('lang-btn');
    if (!langBtn) return;
    langBtn.addEventListener('click', () => {
        currentLang = currentLang === 'cs' ? 'en' : 'cs';
        try {
            localStorage.setItem(LANG_KEY, currentLang);
        } catch { /* ignore */ }
        applyLanguage();
    });
}

function initFromUrl() {
    const p = new URLSearchParams(window.location.search);
    if (p.has('departure')) departureInput.value = p.get('departure');
    if (p.has('mode')) modeSelect.value = p.get('mode');
    if (p.has('maxWalk')) walkSelect.value = p.get('maxWalk');
    if (p.has('minTransfer')) transferSelect.value = p.get('minTransfer');
    if (p.has('wheelchair')) wheelchairCheck.checked = p.get('wheelchair') === 'true';
    if (p.has('count')) countSelect.value = p.get('count');
    updateFiltersDot();

    if (p.has('via') && p.has('viaNames')) {
        const ids = p.get('via').split(',').map(Number);
        const names = p.get('viaNames').split('|');
        selectedVias = ids.map((id, i) => ({ index: id, name: names[i] || String(id) })).filter(v => !Number.isNaN(v.index));
        renderViaChips();
    }

    if (p.has('from') && p.has('to') && p.has('fromName') && p.has('toName')) {
        selectedFrom = { index: Number(p.get('from')), name: p.get('fromName') };
        selectedTo = { index: Number(p.get('to')), name: p.get('toName') };
        fromInput.value = selectedFrom.name;
        toInput.value = selectedTo.name;
        runSearch();
    }
}

setNow();
initLanguageToggle();
applyLanguage();
renderFavoriteRoutes();
renderRecentRoutes();
loadHealth();
initFromUrl();

window.OpenTransitSearchPrefill = async ({ fromStop, departureIso, country }) => {
    if (country && country !== selectedCountry && typeof setCountry === 'function') {
        setCountry(country);
    }
    if (departureIso && departureInput) {
        departureInput.value = departureIso;
    }
    if (modeSelect) modeSelect.value = 'depart';
    selectedTo = null;
    if (toInput) toInput.value = '';
    if (fromStop && fromStop.name) {
        selectedFrom = fromStop;
        if (fromInput) fromInput.value = fromStop.name;
    }
    if (toInput) {
        toInput.focus();
    } else if (fromInput) {
        fromInput.focus();
    }
};


// === Community Connection Reports (Waze 2-step circular icon system) ===
const tripReportsCache = new Map();
const myReportVotes = new Map();

function getClientVoterId() {
    try {
        let id = localStorage.getItem('ot_client_id');
        if (!id) {
            id = 'web-' + Math.random().toString(36).slice(2, 12) + Date.now().toString(36);
            localStorage.setItem('ot_client_id', id);
        }
        return id;
    } catch {
        return 'web-anon';
    }
}

const WAZE_ICONS = {
    crowded: '<path d="M5 13v-2a3 3 0 0 1 3-3h8a3 3 0 0 1 3 3v2"/><path d="M3 13h18v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4z"/><path d="M6 19v2m12-2v2"/>',
    no_wifi: '<path d="M2 8.8a15 15 0 0 1 20 0"/><path d="M5 12.6a10 10 0 0 1 14 0"/><path d="M8.5 16.4a5 5 0 0 1 7 0"/><line x1="3" y1="3" x2="21" y2="21"/>',
    no_power: '<path d="M12 22v-5"/><path d="M9 8V2"/><path d="M15 8V2"/><path d="M18 8v5a6 6 0 0 1-12 0V8z"/>',
    ac_issue: '<line x1="12" y1="2" x2="12" y2="22"/><line x1="4.93" y1="7" x2="19.07" y2="17"/><line x1="19.07" y1="7" x2="4.93" y2="17"/>',
    platform_change: '<path d="M8 7l-5 5 5 5"/><path d="M3 12h18"/><path d="M16 7l5 5-5 5"/>',
    disruption: '<path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/>',
    passenger_issue: '<circle cx="12" cy="12" r="9"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/>',
    staff_issue: '<circle cx="12" cy="8" r="4"/><path d="M4 20a8 8 0 0 1 16 0"/>',
    sub_stand: '<circle cx="12" cy="5" r="2"/><path d="M12 7v8m0-5l-3 3m3-3l3 3m-3 2l-2 5m2-5l2 5"/>',
    sub_full: '<circle cx="12" cy="12" r="9"/><line x1="8" y1="8" x2="16" y2="16"/><line x1="16" y1="8" x2="8" y2="16"/>',
    sub_back: '<path d="M19 12H5"/><path d="M11 6l-6 6 6 6"/>',
    sub_slow: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
    sub_globe_x: '<circle cx="12" cy="12" r="9"/><path d="M3 12h18"/><path d="M12 3a14 14 0 0 1 0 18"/><line x1="4" y1="4" x2="20" y2="20"/>',
    sub_hot: '<circle cx="12" cy="12" r="4"/><path d="M12 2v3m0 14v3M2 12h3m14 0h3M4.9 4.9l2.1 2.1m10 10l2.1 2.1M19.1 4.9l-2.1 2.1m-10 10l-2.1 2.1"/>',
    sub_wind: '<path d="M3 8h11a3 3 0 1 0-3-3"/><path d="M3 12h15a3 3 0 1 1-3 3"/><path d="M3 16h8"/>',
    sub_pin: '<path d="M12 21s-6-5.4-6-10a6 6 0 1 1 12 0c0 4.6-6 10-6 10z"/><circle cx="12" cy="11" r="2"/>',
    sub_stop: '<rect x="6" y="6" width="12" height="12" rx="2"/>',
    sub_bus: '<rect x="4" y="4" width="16" height="13" rx="3"/><path d="M4 11h16M8 17v3m8-3v3"/><circle cx="8" cy="14" r="1"/><circle cx="16" cy="14" r="1"/>',
    sub_wc: '<path d="M7 5v6a5 5 0 0 0 10 0V5"/><path d="M12 16v4m-4 0h8"/>',
    sub_loud: '<polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.5 8.5a5 5 0 0 1 0 7"/><path d="M18.5 5.5a9 9 0 0 1 0 13"/>',
    sub_help: '<path d="M12 5v14M5 12h14"/>',
    sub_speed: '<path d="M4 16a8 8 0 0 1 16 0"/><path d="M12 16l4-5"/>',
    sub_door: '<rect x="5" y="3" width="14" height="18" rx="2"/><circle cx="15" cy="12" r="1"/>'
};

const WAZE_REPORT_CATS = [
    {
        id: 'crowded', cs: 'Plný spoj', en: 'Crowded', bg: '#FF5514', fg: '#101012',
        subs: [
            { id: 'few_seats', cs: 'Málo míst', en: 'Few seats', icon: 'crowded' },
            { id: 'standing', cs: 'Jen stání', en: 'Standing only', icon: 'sub_stand' },
            { id: 'packed', cs: 'Narváno', en: 'Packed full', icon: 'sub_full' },
            { id: 'free_back', cs: 'Vzadu volno', en: 'Space in back', icon: 'sub_back' }
        ]
    },
    {
        id: 'no_wifi', cs: 'Wi-Fi', en: 'Wi-Fi', bg: '#FFD000', fg: '#101012',
        subs: [
            { id: 'down', cs: 'Nejde vůbec', en: 'Completely down', icon: 'no_wifi' },
            { id: 'no_net', cs: 'Bez internetu', en: 'No internet', icon: 'sub_globe_x' },
            { id: 'slow', cs: 'Pomalá', en: 'Very slow', icon: 'sub_slow' }
        ]
    },
    {
        id: 'no_power', cs: 'Zásuvky', en: 'Sockets', bg: '#00F0FF', fg: '#101012',
        subs: [
            { id: 'dead', cs: 'Bez proudu', en: 'No power', icon: 'no_power' },
            { id: 'partial', cs: 'Jen část', en: 'Some broken', icon: 'disruption' },
            { id: 'missing', cs: 'Nejsou tu', en: 'Not equipped', icon: 'sub_full' }
        ]
    },
    {
        id: 'ac_issue', cs: 'Klima', en: 'AC / Heat', bg: '#008CFF', fg: '#ffffff',
        subs: [
            { id: 'hot', cs: 'Vedro', en: 'Too hot', icon: 'sub_hot' },
            { id: 'cold', cs: 'Zima', en: 'Too cold', icon: 'ac_issue' },
            { id: 'stuffy', cs: 'Nedýchatelno', en: 'Stuffy air', icon: 'sub_wind' }
        ]
    },
    {
        id: 'platform_change', cs: 'Nástupiště', en: 'Platform', bg: '#BB00FF', fg: '#ffffff',
        subs: [
            { id: 'track', cs: 'Jiná kolej', en: 'Changed track', icon: 'platform_change' },
            { id: 'moved', cs: 'Posunuto', en: 'Stop moved', icon: 'sub_pin' },
            { id: 'side', cs: 'Jiná strana', en: 'Other side', icon: 'sub_door' }
        ]
    },
    {
        id: 'disruption', cs: 'Porucha', en: 'Incident', bg: '#FF002B', fg: '#ffffff',
        subs: [
            { id: 'stopped', cs: 'Stojíme', en: 'Stopped on line', icon: 'sub_stop' },
            { id: 'fault', cs: 'Závada', en: 'Vehicle fault', icon: 'disruption' },
            { id: 'replacement', cs: 'Náhradní bus', en: 'Replacement bus', icon: 'sub_bus' },
            { id: 'wc_closed', cs: 'Zavřené WC', en: 'WC closed', icon: 'sub_wc' }
        ]
    },
    {
        id: 'passenger_issue', cs: 'Cestující', en: 'Passenger', bg: '#FF0088', fg: '#ffffff',
        subs: [
            { id: 'loud', cs: 'Hluk', en: 'Loud / disruptive', icon: 'sub_loud' },
            { id: 'aggressive', cs: 'Agresivita', en: 'Aggressive', icon: 'passenger_issue' },
            { id: 'help', cs: 'Potřebuje pomoc', en: 'Needs help', icon: 'sub_help' }
        ]
    },
    {
        id: 'staff_issue', cs: 'Posádka', en: 'Crew', bg: '#5500FF', fg: '#ffffff',
        subs: [
            { id: 'rude', cs: 'Nepříjemný', en: 'Unpleasant', icon: 'staff_issue' },
            { id: 'unsafe', cs: 'Rychlá jízda', en: 'Reckless driving', icon: 'sub_speed' },
            { id: 'doors', cs: 'Neotevřel dveře', en: 'Missed doors', icon: 'sub_door' }
        ]
    }
];

function wazeIconSvg(key) {
    return `<svg viewBox="0 0 24 24" aria-hidden="true">${WAZE_ICONS[key] || WAZE_ICONS.disruption}</svg>`;
}

function getReportCat(catId) {
    return WAZE_REPORT_CATS.find(c => c.id === catId) || WAZE_REPORT_CATS[0];
}

function formatReportSubLabel(cat, subId) {
    if (!subId) return '';
    const found = cat.subs.find(s => s.id === subId || s.cs === subId || s.en === subId);
    if (!found) return subId;
    return currentLang === 'en' ? found.en : found.cs;
}

function formatReportAge(iso) {
    const ms = Date.now() - new Date(iso).getTime();
    const min = Math.max(0, Math.floor(ms / 60000));
    if (min < 1) return currentLang === 'en' ? 'just now' : 'právě teď';
    if (min < 60) return currentLang === 'en' ? `${min}m ago` : `před ${min} min`;
    const h = Math.floor(min / 60);
    return currentLang === 'en' ? `${h}h ago` : `před ${h} h`;
}

function renderLegReportStrip(stripEl, reports) {
    if (!stripEl) return;
    if (!reports || reports.length === 0) {
        stripEl.innerHTML = '';
        stripEl.classList.add('hidden');
        return;
    }
    const isEn = currentLang === 'en';
    stripEl.innerHTML = reports.slice(0, 4).map(r => {
        const cat = getReportCat(r.category);
        const subLbl = formatReportSubLabel(cat, r.subCategory);
        const lbl = subLbl ? `${isEn ? cat.en : cat.cs} · ${subLbl}` : (isEn ? cat.en : cat.cs);
        return `
            <span class="leg-report-pill" style="background:${cat.bg};color:${cat.fg}" title="${escapeHtml(r.note || lbl)}">
                <span class="leg-report-pill-ic">${wazeIconSvg(cat.id)}</span>
                <span>${escapeHtml(lbl)} (${r.confirms})</span>
            </span>
        `;
    }).join('');
    stripEl.classList.remove('hidden');
}

async function loadBatchReportsForContainer(container) {
    const strips = Array.from(container.querySelectorAll('.leg-reports-strip[data-trip-id]'));
    if (!strips.length) return;
    const byCountry = new Map();
    for (const s of strips) {
        const tid = Number(s.dataset.tripId);
        const cc = (s.dataset.country || selectedCountry || 'cz').toLowerCase();
        if (!tid) continue;
        if (!byCountry.has(cc)) byCountry.set(cc, new Set());
        byCountry.get(cc).add(tid);
    }
    const today = new Date().toISOString().slice(0, 10);
    for (const [cc, idSet] of byCountry.entries()) {
        try {
            const ids = Array.from(idSet).join(',');
            const res = await fetch(`/api/reports?tripIds=${encodeURIComponent(ids)}&country=${encodeURIComponent(cc)}&date=${encodeURIComponent(today)}`);
            if (!res.ok) continue;
            const data = await res.json();
            const map = data?.reports || {};
            for (const s of strips) {
                if ((s.dataset.country || selectedCountry || 'cz').toLowerCase() !== cc) continue;
                const tid = s.dataset.tripId;
                const list = map[tid] || [];
                tripReportsCache.set(`${cc}:${tid}`, list);
                renderLegReportStrip(s, list);
            }
        } catch { /* ignore */ }
    }
}

function renderInlineReportsPanel(panelEl, trip, cc, reports) {
    if (!panelEl) return;
    const isEn = currentLang === 'en';
    const list = Array.isArray(reports) ? reports : [];
    const itemsHtml = list.length ? list.map(r => {
        const cat = getReportCat(r.category);
        const subLbl = formatReportSubLabel(cat, r.subCategory);
        const title = subLbl ? `${isEn ? cat.en : cat.cs} · ${subLbl}` : (isEn ? cat.en : cat.cs);
        const subObj = cat.subs.find(s => s.id === r.subCategory);
        const iconKey = subObj ? subObj.icon : cat.id;
        const myVote = myReportVotes.get(r.id);
        return `
            <div class="trip-report-card">
                <div class="trip-report-top">
                    <div class="trip-report-left">
                        <span class="trip-report-ic" style="background:${cat.bg};color:${cat.fg}">${wazeIconSvg(iconKey)}</span>
                        <span class="trip-report-label">${escapeHtml(title)}</span>
                        ${r.onSite ? `<span class="trip-report-onsite">${isEn ? 'On-site' : 'Z místa'}</span>` : ''}
                    </div>
                    <span class="trip-report-age">${escapeHtml(formatReportAge(r.createdAtUtc))}</span>
                </div>
                ${r.note ? `<div class="trip-report-note">${escapeHtml(r.note)}</div>` : ''}
                <div class="trip-report-actions">
                    <button type="button" class="trip-report-vote${myVote === 'confirm' ? ' voted' : ''}" data-rep-id="${escapeHtml(r.id)}" data-vote="confirm">${isEn ? 'Confirm' : 'Potvrdit'} (${r.confirms})</button>
                    <button type="button" class="trip-report-vote ok${myVote === 'resolve' ? ' voted' : ''}" data-rep-id="${escapeHtml(r.id)}" data-vote="resolve">${isEn ? 'Resolved' : 'Už OK'} (${r.resolved})</button>
                </div>
            </div>
        `;
    }).join('') : `<div class="trip-report-empty">${isEn ? 'No active passenger reports on this connection.' : 'Zatím žádná aktivní hlášení na tomto spoji.'}</div>`;

    panelEl.innerHTML = `
        <div class="leg-reports-panel-head">
            <span class="leg-reports-panel-title">${isEn ? 'Passenger reports' : 'Hlášení cestujících'}</span>
            <button type="button" class="leg-report-add-btn">+ ${isEn ? 'Report' : 'Nahlásit'}</button>
        </div>
        ${itemsHtml}
    `;

    panelEl.querySelector('.leg-report-add-btn')?.addEventListener('click', () => {
        openWazeReportModal(trip, cc, (newRep) => {
            const cur = (tripReportsCache.get(`${cc}:${trip.tripId}`) || []).filter(x => x.id !== newRep.id);
            const updated = [newRep, ...cur];
            tripReportsCache.set(`${cc}:${trip.tripId}`, updated);
            renderInlineReportsPanel(panelEl, trip, cc, updated);
            const strip = panelEl.closest('.leg-card')?.querySelector('.leg-reports-strip');
            if (strip) renderLegReportStrip(strip, updated);
        });
    });

    panelEl.querySelectorAll('.trip-report-vote').forEach(btn => {
        btn.addEventListener('click', async () => {
            const repId = btn.dataset.repId;
            const action = btn.dataset.vote;
            btn.disabled = true;
            try {
                const res = await fetch(`/api/reports/${encodeURIComponent(repId)}/vote`, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json', 'X-Client-Id': getClientVoterId() },
                    body: JSON.stringify({ action })
                });
                if (!res.ok) return;
                const data = await res.json();
                myReportVotes.set(repId, action);
                let cur = tripReportsCache.get(`${cc}:${trip.tripId}`) || [];
                if (data.hidden) {
                    cur = cur.filter(x => x.id !== repId);
                } else if (data.report) {
                    cur = cur.map(x => x.id === repId ? data.report : x);
                }
                tripReportsCache.set(`${cc}:${trip.tripId}`, cur);
                renderInlineReportsPanel(panelEl, trip, cc, cur);
                const strip = panelEl.closest('.leg-card')?.querySelector('.leg-reports-strip');
                if (strip) renderLegReportStrip(strip, cur);
            } finally {
                btn.disabled = false;
            }
        });
    });
}

function openWazeReportModal(trip, cc, onCreated) {
    document.querySelector('.waze-modal-backdrop')?.remove();
    const isEn = currentLang === 'en';
    const backdrop = document.createElement('div');
    backdrop.className = 'waze-modal-backdrop';
    let selCat = null;
    let selSub = null;
    let showNote = false;
    let noteVal = '';
    let errText = '';

    function renderModal() {
        const cat = selCat ? getReportCat(selCat) : null;
        backdrop.innerHTML = `
            <div class="waze-modal" role="dialog" aria-modal="true">
                <div class="waze-modal-head">
                    <div class="waze-modal-head-left">
                        ${cat ? `<button type="button" class="waze-modal-back">← ${isEn ? 'Back' : 'Zpět'}</button>` : ''}
                        <span class="waze-modal-title">${cat ? escapeHtml(isEn ? cat.en : cat.cs) : (isEn ? 'Report connection status' : 'Co se děje ve spoji?')}</span>
                    </div>
                    <button type="button" class="waze-modal-close" aria-label="Close">✕</button>
                </div>
                ${!cat ? `
                    <div class="waze-icon-grid">
                        ${WAZE_REPORT_CATS.map(c => `
                            <button type="button" class="waze-icon-btn" data-cat="${c.id}">
                                <span class="waze-circle" style="background:${c.bg};color:${c.fg}">${wazeIconSvg(c.id)}</span>
                                <span>${escapeHtml(isEn ? c.en : c.cs)}</span>
                            </button>
                        `).join('')}
                    </div>
                ` : `
                    <div class="waze-icon-grid subs">
                        ${cat.subs.map(s => `
                            <button type="button" class="waze-icon-btn${selSub === s.id ? ' sel' : ''}" data-sub="${s.id}">
                                <span class="waze-circle" style="background:${cat.bg};color:${cat.fg}">${wazeIconSvg(s.icon)}</span>
                                <span>${escapeHtml(isEn ? s.en : s.cs)}</span>
                            </button>
                        `).join('')}
                    </div>
                    ${!showNote ? `<button type="button" class="waze-note-toggle">+ ${isEn ? 'Add optional note' : 'Přidat volitelnou poznámku'}</button>` : `
                        <textarea class="waze-note-input" rows="2" maxlength="120" placeholder="${isEn ? 'Short note (optional, max 120 chars)…' : 'Krátká poznámka (volitelné, max 120 znaků)…'}">${escapeHtml(noteVal)}</textarea>
                    `}
                    ${errText ? `<div class="waze-err">${escapeHtml(errText)}</div>` : ''}
                    <button type="button" class="waze-send-btn">${isEn ? 'Send report' : 'Odeslat hlášení'}</button>
                `}
            </div>
        `;

        backdrop.querySelector('.waze-modal-close')?.addEventListener('click', () => backdrop.remove());
        backdrop.querySelector('.waze-modal-back')?.addEventListener('click', () => { selCat = null; selSub = null; showNote = false; errText = ''; renderModal(); });
        backdrop.querySelectorAll('[data-cat]').forEach(b => b.addEventListener('click', () => { selCat = b.dataset.cat; selSub = null; showNote = false; errText = ''; renderModal(); }));
        backdrop.querySelectorAll('[data-sub]').forEach(b => b.addEventListener('click', () => { selSub = (selSub === b.dataset.sub) ? null : b.dataset.sub; renderModal(); }));
        backdrop.querySelector('.waze-note-toggle')?.addEventListener('click', () => { showNote = true; renderModal(); backdrop.querySelector('.waze-note-input')?.focus(); });
        backdrop.querySelector('.waze-note-input')?.addEventListener('input', (e) => { noteVal = e.target.value; });
        backdrop.querySelector('.waze-send-btn')?.addEventListener('click', async (e) => {
            const btn = e.currentTarget;
            btn.disabled = true;
            errText = '';
            try {
                const today = new Date().toISOString().slice(0, 10);
                const res = await fetch('/api/reports', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json', 'X-Client-Id': getClientVoterId() },
                    body: JSON.stringify({
                        country: cc || selectedCountry || 'cz',
                        tripId: Number(trip.tripId),
                        date: today,
                        category: selCat,
                        subCategory: selSub,
                        note: noteVal.trim() || null,
                        onSite: false
                    })
                });
                const data = await res.json();
                if (!res.ok) {
                    errText = data?.error || (isEn ? 'Could not submit report.' : 'Nepodařilo se odeslat hlášení.');
                    renderModal();
                    return;
                }
                myReportVotes.set(data.id, 'confirm');
                backdrop.remove();
                if (onCreated) onCreated(data);
            } catch {
                errText = isEn ? 'Network error.' : 'Chyba sítě.';
                renderModal();
            }
        });
    }

    backdrop.addEventListener('click', (e) => { if (e.target === backdrop) backdrop.remove(); });
    document.body.appendChild(backdrop);
    renderModal();
}

// ===== Web Search Tabs: Spojení | Odjezdy | Spoj =====
(function initWebDeparturesAndTrips() {
    const tabsWrap = document.getElementById('search-mode-tabs');
    const pill = document.getElementById('search-mode-pill');
    const searchForm = document.getElementById('search-form');
    const depForm = document.getElementById('departures-form');
    const tripsForm = document.getElementById('trips-form');
    const quickPlaces = document.getElementById('quick-places-wrap');
    const depStopInput = document.getElementById('dep-stop-input');
    const depStopDropdown = document.getElementById('dep-stop-dropdown');
    const depTimeInput = document.getElementById('dep-time-input');
    const depNowBtn = document.getElementById('dep-now-btn');
    const tripQueryInput = document.getElementById('trip-query-input');
    const tripDateInput = document.getElementById('trip-date-input');
    const resultsList = document.getElementById('results-list');
    const resultsMeta = document.getElementById('results-meta');
    const earlierWrap = document.getElementById('earlier-wrap');
    const laterWrap = document.getElementById('later-wrap');
    if (!tabsWrap || !pill || !depForm || !tripsForm) return;

    let activeSearchTab = 'routes';
    let selectedDepStop = null;
    let depAcTimer = null;

    const toLocalDateTimeValue = (d) => {
        const p = n => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
    };
    const toLocalDateValue = (d) => {
        const p = n => String(n).padStart(2, '0');
        return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
    };

    const setNowDefaults = () => {
        const now = new Date();
        if (depTimeInput && !depTimeInput.value) depTimeInput.value = toLocalDateTimeValue(now);
        if (tripDateInput && !tripDateInput.value) tripDateInput.value = toLocalDateValue(now);
    };
    setNowDefaults();

    const updateTabLabels = () => {
        const isEn = currentLang === 'en';
        const setTxt = (sel, cs, en) => { const el = document.querySelector(sel); if (el) el.textContent = isEn ? en : cs; };
        setTxt('.web-dep-tab-label', 'Odjezdy', 'Departures');
        setTxt('.web-trips-tab-label', 'Spoj', 'Trips');
        setTxt('.web-dep-stop-label', 'Zastávka / stanice', 'Stop / station');
        setTxt('.web-dep-btn-label', 'Zobrazit odjezdy', 'Show departures');
        setTxt('.web-trip-query-label', 'Číslo vlaku, linka nebo kód spoje', 'Train number, line or trip code');
        setTxt('.web-trip-date-label', 'Datum', 'Date');
        setTxt('.web-trip-btn-label', 'Vyhledat spoj', 'Find trip');
    };
    updateTabLabels();

    const switchTab = (tab) => {
        activeSearchTab = tab;
        const idx = tab === 'departures' ? 1 : (tab === 'trips' ? 2 : 0);
        pill.style.transform = `translateX(${idx * 100}%)`;
        tabsWrap.querySelectorAll('.search-mode-btn').forEach(b => {
            const act = b.dataset.searchTab === tab;
            b.classList.toggle('active', act);
            b.setAttribute('aria-selected', act ? 'true' : 'false');
        });
        searchForm.classList.toggle('hidden', tab !== 'routes');
        depForm.classList.toggle('hidden', tab !== 'departures');
        tripsForm.classList.toggle('hidden', tab !== 'trips');
        if (quickPlaces) quickPlaces.classList.toggle('hidden', tab !== 'routes');
        if (tab !== 'routes') {
            earlierWrap?.classList.add('hidden');
            laterWrap?.classList.add('hidden');
            setNowDefaults();
        }
        updateTabLabels();
    };

    tabsWrap.querySelectorAll('.search-mode-btn').forEach(btn => {
        btn.addEventListener('click', () => switchTab(btn.dataset.searchTab));
    });

    depNowBtn?.addEventListener('click', () => {
        depTimeInput.value = toLocalDateTimeValue(new Date());
    });

    // Stop autocomplete for Departures tab
    depStopInput?.addEventListener('input', () => {
        selectedDepStop = null;
        clearTimeout(depAcTimer);
        const q = depStopInput.value.trim();
        if (q.length < 2) {
            depStopDropdown.classList.add('hidden');
            depStopDropdown.innerHTML = '';
            return;
        }
        depAcTimer = setTimeout(async () => {
            try {
                const cc = selectedCountry || 'cz';
                const res = await fetch(`/api/stops/search?q=${encodeURIComponent(q)}&limit=8&country=${encodeURIComponent(cc)}`);
                if (!res.ok) return;
                const stops = await res.json();
                if (!Array.isArray(stops) || stops.length === 0) {
                    depStopDropdown.classList.add('hidden');
                    return;
                }
                depStopDropdown.innerHTML = stops.map((s, i) => `
                    <div class="autocomplete-item" data-idx="${i}">
                        <span>${escapeHtml(s.name)}</span>
                        ${s.stopCount > 1 ? `<span style="font-size:11px;color:var(--text-tertiary)">${s.stopCount}</span>` : ''}
                    </div>
                `).join('');
                depStopDropdown.classList.remove('hidden');
                depStopDropdown.querySelectorAll('.autocomplete-item').forEach(item => {
                    item.addEventListener('mousedown', (e) => {
                        e.preventDefault();
                        const s = stops[Number(item.dataset.idx)];
                        selectedDepStop = s;
                        depStopInput.value = s.name;
                        depStopDropdown.classList.add('hidden');
                        depForm.requestSubmit();
                    });
                });
            } catch { }
        }, 160);
    });

    document.addEventListener('click', (e) => {
        if (depStopDropdown && !depStopDropdown.contains(e.target) && e.target !== depStopInput) {
            depStopDropdown.classList.add('hidden');
        }
    });

    const loadTripDetailIntoPanel = async (panelEl, tripId, dateStr) => {
        if (panelEl.dataset.loaded === '1') {
            panelEl.classList.toggle('hidden');
            return;
        }
        const isEn = currentLang === 'en';
        panelEl.classList.remove('hidden');
        panelEl.innerHTML = `<div style="font-size:12.5px;color:var(--text-secondary)">${isEn ? 'Loading stops & vehicle plan…' : 'Načítám zastávky a plánek spoje…'}</div>`;
        const cc = selectedCountry || 'cz';
        try {
            const [stopsRes, infoRes] = await Promise.all([
                fetch(`/api/trips/${tripId}/stops?country=${encodeURIComponent(cc)}`),
                fetch(`/api/trip-info?tripId=${tripId}&country=${encodeURIComponent(cc)}${dateStr ? `&date=${encodeURIComponent(dateStr)}` : ''}`)
            ]);
            const stopsData = stopsRes.ok ? await stopsRes.json() : null;
            const infoData = infoRes.ok ? await infoRes.json() : null;
            const stops = stopsData?.stops || [];

            const stopsHtml = stops.length ? `
                <div class="leg-full-stops" style="border-top:none;padding-top:0">
                    ${stops.map((st, idx) => `
                        <div class="leg-stop-row${idx === 0 ? '' : (idx === stops.length - 1 ? ' arrival' : ' intermediate')}">
                            <span class="leg-stop-time">${escapeHtml(st.time || '')}</span>
                            <span class="leg-dot"></span>
                            <span class="leg-stop-name">
                                <span>${escapeHtml(st.name)}</span>
                                <span class="stop-badges">
                                    ${st.platformCode ? `<span class="platform-chip">${isEn ? 'plat.' : 'nást.'} ${escapeHtml(st.platformCode)}</span>` : ''}
                                    ${st.zoneId ? `<span class="stop-zone-chip">${escapeHtml(st.zoneId)}</span>` : ''}
                                </span>
                            </span>
                        </div>
                    `).join('')}
                </div>
            ` : `<div style="font-size:12.5px;color:var(--text-tertiary)">${isEn ? 'No stop list available.' : 'Zastávky nejsou k dispozici.'}</div>`;

            panelEl.innerHTML = `<div class="dep-comp-wrap hidden"></div>${stopsHtml}`;
            const compWrap = panelEl.querySelector('.dep-comp-wrap');
            if (compWrap && infoData?.composition) {
                renderInlineComposition(compWrap, infoData.composition);
            }
            panelEl.dataset.loaded = '1';
        } catch {
            panelEl.innerHTML = `<div style="font-size:12.5px;color:#f87171">${isEn ? 'Failed to load trip details.' : 'Nepodařilo se načíst detail spoje.'}</div>`;
        }
    };

    const renderDelayPillHtml = (delayMin, delaySec) => {
        if (delayMin == null && delaySec == null) return '';
        const m = delayMin != null ? delayMin : Math.round(delaySec / 60);
        if (m >= 5) return `<span class="delay-pill very-late">+${m} min</span>`;
        if (m >= 1) return `<span class="delay-pill late">+${m} min</span>`;
        if (m <= -1) return `<span class="delay-pill early">${m} min</span>`;
        return `<span class="delay-pill ontime">${currentLang === 'en' ? 'On time' : 'Včas'}</span>`;
    };

    // Submit Departures board
    depForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const isEn = currentLang === 'en';
        const cc = selectedCountry || 'cz';
        const q = depStopInput.value.trim();
        if (!q) return;

        resultsList.innerHTML = `<div class="card" style="padding:18px;text-align:center;color:var(--text-secondary)">${isEn ? 'Loading departures…' : 'Načítám odjezdy…'}</div>`;
        resultsMeta?.classList.add('hidden');
        earlierWrap?.classList.add('hidden');
        laterWrap?.classList.add('hidden');

        try {
            let stop = selectedDepStop;
            if (!stop) {
                const sRes = await fetch(`/api/stops/search?q=${encodeURIComponent(q)}&limit=1&country=${encodeURIComponent(cc)}`);
                const sArr = sRes.ok ? await sRes.json() : [];
                if (!sArr.length) {
                    resultsList.innerHTML = `<div class="card" style="padding:18px;color:var(--text-secondary)">${isEn ? 'Stop not found.' : 'Zastávka nebyla nalezena.'}</div>`;
                    return;
                }
                stop = sArr[0];
                selectedDepStop = stop;
                depStopInput.value = stop.name;
            }
            const timeVal = depTimeInput.value || toLocalDateTimeValue(new Date());
            const res = await fetch(`/api/stops/${stop.index}/departures?time=${encodeURIComponent(timeVal)}&limit=35&country=${encodeURIComponent(cc)}`);
            if (!res.ok) throw new Error('HTTP ' + res.status);
            const data = await res.json();
            const deps = data.departures || [];

            if (!deps.length) {
                resultsList.innerHTML = `<div class="card" style="padding:18px;color:var(--text-secondary)">${isEn ? 'No upcoming departures found.' : 'Žádné nejbližší odjezdy nebyly nalezeny.'}</div>`;
                return;
            }

            resultsList.innerHTML = `
                <div class="dep-board-card">
                    <div class="dep-board-head">
                        <div>
                            <div class="dep-board-title">${escapeHtml(data.stopName || stop.name)}</div>
                            <div class="dep-board-sub">${deps.length} ${isEn ? 'departures' : 'odjezdů'} • ${escapeHtml((data.queryTime || timeVal).replace('T', ' '))}</div>
                        </div>
                    </div>
                    <div class="dep-board-list">
                        ${deps.map((d, i) => {
                            const lineLbl = d.shortName && !(d.line || '').includes(d.shortName)
                                ? `${d.line || d.routeShortName || ''} ${d.shortName}`.trim()
                                : (d.line || d.routeShortName || d.shortName || '');
                            const inStr = d.inMinutes <= 0 ? (isEn ? 'now' : 'teď') : (d.inMinutes < 60 ? (isEn ? `in ${d.inMinutes}m` : `za ${d.inMinutes} min`) : '');
                            return `
                                <div class="dep-row" data-dep-idx="${i}">
                                    <div class="dep-row-main">
                                        <div class="dep-time-col">
                                            <span class="dep-time-main">${escapeHtml(d.departureTime || '')}</span>
                                            ${inStr ? `<span class="dep-in-min">${escapeHtml(inStr)}</span>` : ''}
                                        </div>
                                        <div class="dep-mid-col">
                                            <div class="dep-line-row">
                                                <span class="meta-pill" style="background:var(--accent-primary);color:#fff;font-weight:700">${escapeHtml(lineLbl)}</span>
                                                ${renderDelayPillHtml(d.liveDelayMinutes, d.liveDelaySeconds)}
                                                <span class="dep-headsign">→ ${escapeHtml(d.headsign || '')}</span>
                                            </div>
                                            ${d.agencyName ? `<div class="dep-agency">${escapeHtml(d.agencyName)}</div>` : ''}
                                        </div>
                                        <div class="dep-right-col">
                                            ${d.platformCode ? `<span class="platform-chip">${isEn ? 'plat.' : 'nást.'} ${escapeHtml(d.platformCode)}</span>` : ''}
                                        </div>
                                    </div>
                                    <div class="dep-expand-panel hidden"></div>
                                </div>
                            `;
                        }).join('')}
                    </div>
                </div>
            `;

            resultsList.querySelectorAll('.dep-row').forEach(row => {
                const d = deps[Number(row.dataset.depIdx)];
                const main = row.querySelector('.dep-row-main');
                const panel = row.querySelector('.dep-expand-panel');
                main.addEventListener('click', () => loadTripDetailIntoPanel(panel, d.tripId, d.date));
            });
        } catch {
            resultsList.innerHTML = `<div class="card" style="padding:18px;color:#f87171">${isEn ? 'Failed to load departures.' : 'Nepodařilo se načíst odjezdy.'}</div>`;
        }
    });

    // Submit Trips search
    tripsForm.addEventListener('submit', async (e) => {
        e.preventDefault();
        const isEn = currentLang === 'en';
        const cc = selectedCountry || 'cz';
        const rawQ = tripQueryInput.value.trim();
        if (!rawQ) return;

        resultsList.innerHTML = `<div class="card" style="padding:18px;text-align:center;color:var(--text-secondary)">${isEn ? 'Searching trips…' : 'Hledám spoje…'}</div>`;
        resultsMeta?.classList.add('hidden');
        earlierWrap?.classList.add('hidden');
        laterWrap?.classList.add('hidden');

        try {
            const dateStr = tripDateInput.value || toLocalDateValue(new Date());
            // Support direct OT-XX-123456 connection code lookup!
            const otMatch = rawQ.match(/^OT-([A-Za-z]{2})-(\d+)$/i);
            if (otMatch) {
                const codeCc = otMatch[1].toLowerCase();
                const tid = Number(otMatch[2]);
                const stopsRes = await fetch(`/api/trips/${tid}/stops?country=${encodeURIComponent(codeCc)}`);
                if (!stopsRes.ok) {
                    resultsList.innerHTML = `<div class="card" style="padding:18px;color:var(--text-secondary)">${isEn ? 'Trip code not found.' : 'Kód spoje nebyl nalezen.'}</div>`;
                    return;
                }
                const sData = await stopsRes.json();
                const first = sData.stops?.[0];
                const last = sData.stops?.[sData.stops.length - 1];
                const lbl = [sData.routeShortName, sData.shortName].filter(Boolean).join(' ') || rawQ;
                resultsList.innerHTML = `
                    <div class="dep-board-card">
                        <div class="dep-row">
                            <div class="dep-row-main">
                                <div class="dep-time-col">
                                    <span class="dep-time-main">${escapeHtml(first?.time || '')}</span>
                                    <span class="dep-in-min">${escapeHtml(last?.time || '')}</span>
                                </div>
                                <div class="dep-mid-col">
                                    <div class="dep-line-row">
                                        <span class="meta-pill" style="background:var(--accent-primary);color:#fff;font-weight:700">${escapeHtml(lbl)}</span>
                                        <span class="dep-headsign">${escapeHtml(first?.name || '')} → ${escapeHtml(last?.name || sData.headsign || '')}</span>
                                    </div>
                                    <div class="dep-agency">${escapeHtml(rawQ.toUpperCase())}</div>
                                </div>
                            </div>
                            <div class="dep-expand-panel"></div>
                        </div>
                    </div>
                `;
                const panel = resultsList.querySelector('.dep-expand-panel');
                await loadTripDetailIntoPanel(panel, tid, dateStr);
                return;
            }

            const res = await fetch(`/api/trips/search?q=${encodeURIComponent(rawQ)}&date=${encodeURIComponent(dateStr)}&limit=25&country=${encodeURIComponent(cc)}`);
            if (!res.ok) throw new Error('HTTP ' + res.status);
            const data = await res.json();
            const trips = data.trips || [];

            if (!trips.length) {
                resultsList.innerHTML = `<div class="card" style="padding:18px;color:var(--text-secondary)">${isEn ? 'No matching trips found.' : 'Žádné odpovídající spoje nebyly nalezeny.'}</div>`;
                return;
            }

            resultsList.innerHTML = `
                <div class="dep-board-card">
                    <div class="dep-board-head">
                        <div>
                            <div class="dep-board-title">${isEn ? 'Trips matching' : 'Nalezené spoje pro'} „${escapeHtml(rawQ)}“</div>
                            <div class="dep-board-sub">${trips.length} ${isEn ? 'trips' : 'spojů'} • ${escapeHtml(dateStr)}</div>
                        </div>
                    </div>
                    <div class="dep-board-list">
                        ${trips.map((tr, i) => {
                            const lineLbl = tr.shortName && !(tr.line || '').includes(tr.shortName)
                                ? `${tr.line || tr.routeShortName || ''} ${tr.shortName}`.trim()
                                : (tr.line || tr.routeShortName || tr.shortName || '');
                            return `
                                <div class="dep-row" data-trip-idx="${i}">
                                    <div class="dep-row-main">
                                        <div class="dep-time-col">
                                            <span class="dep-time-main">${escapeHtml(tr.firstDepartureTime || '')}</span>
                                            <span class="dep-in-min">${escapeHtml(tr.lastArrivalTime || '')}</span>
                                        </div>
                                        <div class="dep-mid-col">
                                            <div class="dep-line-row">
                                                <span class="meta-pill" style="background:var(--accent-primary);color:#fff;font-weight:700">${escapeHtml(lineLbl)}</span>
                                                ${renderDelayPillHtml(tr.liveDelayMinutes, tr.liveDelaySeconds)}
                                                <span class="dep-headsign">${escapeHtml(tr.firstStop?.name || '')} → ${escapeHtml(tr.lastStop?.name || tr.headsign || '')}</span>
                                            </div>
                                            <div class="dep-agency">${escapeHtml(tr.agencyName || '')} • OT-${cc.toUpperCase()}-${tr.tripId}</div>
                                        </div>
                                    </div>
                                    <div class="dep-expand-panel hidden"></div>
                                </div>
                            `;
                        }).join('')}
                    </div>
                </div>
            `;

            resultsList.querySelectorAll('.dep-row').forEach(row => {
                const tr = trips[Number(row.dataset.tripIdx)];
                const main = row.querySelector('.dep-row-main');
                const panel = row.querySelector('.dep-expand-panel');
                main.addEventListener('click', () => loadTripDetailIntoPanel(panel, tr.tripId, tr.date || dateStr));
            });
        } catch {
            resultsList.innerHTML = `<div class="card" style="padding:18px;color:#f87171">${isEn ? 'Failed to search trips.' : 'Nepodařilo se vyhledat spoje.'}</div>`;
        }
    });
})();
