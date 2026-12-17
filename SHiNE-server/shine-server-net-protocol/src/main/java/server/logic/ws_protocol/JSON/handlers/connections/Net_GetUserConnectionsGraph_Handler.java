package server.logic.ws_protocol.JSON.handlers.connections;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_GetUserConnectionsGraph_Request;
import server.logic.ws_protocol.JSON.handlers.connections.entyties.Net_GetUserConnectionsGraph_Response;
import server.logic.ws_protocol.JSON.handlers.profile.AvatarValueParser;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;
import shine.db.MsgSubType;
import shine.db.dao.ConnectionsStateDAO;
import shine.db.sql.CurrentUsersSql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public class Net_GetUserConnectionsGraph_Handler implements JsonMessageHandler {
    private static final Pattern AR_TX_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{43}$");
    private static final Pattern AVATAR_AR_TOKEN_PATTERN = Pattern.compile("(?:^|,)\\s*AR:([A-Za-z0-9_-]{43})\\s*(?:,|$)");

    @Override
    public Net_Response handle(Net_Request baseRequest, ConnectionContext ctx) throws Exception {
        Net_GetUserConnectionsGraph_Request req = (Net_GetUserConnectionsGraph_Request) baseRequest;
        String requestedLogin = (req.getLogin() == null || req.getLogin().isBlank()) ? "" : req.getLogin().trim();
        if (requestedLogin.isEmpty()) {
            if (ctx != null && ctx.isAuthenticatedUser()) {
                requestedLogin = ctx.getLogin();
            } else {
                return NetExceptionResponseFactory.error(req, 422, "LOGIN_REQUIRED", "Нужно передать login пользователя");
            }
        }

        try (Connection c = shine.db.DbController.getInstance().getConnection()) {
            String canonicalLogin = findCanonicalLogin(c, requestedLogin);
            if (canonicalLogin == null) {
                return NetExceptionResponseFactory.error(req, 404, "USER_NOT_FOUND", "Пользователь не найден");
            }

            List<String> outFriends = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_FRIEND);
            List<String> inFriends = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_FRIEND);
            List<String> outCloseFriends = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_CLOSE_FRIEND);
            List<String> inCloseFriends = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_CLOSE_FRIEND);
            List<String> outContacts = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_CONTACT);
            List<String> inContacts = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_CONTACT);
            List<String> outFollows = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_FOLLOW);
            List<String> inFollows = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_FOLLOW);
            List<String> outSpouses = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_SPOUSE);
            List<String> inSpouses = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_SPOUSE);
            List<String> outParents = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_PARENT);
            List<String> inParents = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_PARENT);
            List<String> outChildren = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_CHILD);
            List<String> inChildren = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_CHILD);
            List<String> outSiblings = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_SIBLING);
            List<String> inSiblings = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_SIBLING);
            // Legacy 60/61 are accepted by the protocol but intentionally not surfaced by current UI.
            List<String> outKnownPersons = List.of();
            List<String> inKnownPersons = List.of();
            List<String> outOfficialAccounts = listEffectiveConfirmation(c, canonicalLogin, 80, true);
            List<String> inOfficialAccounts = listEffectiveConfirmation(c, canonicalLogin, 80, false);
            List<String> outShineConfirmed = listEffectiveConfirmation(c, canonicalLogin, 70, true);
            List<String> inShineConfirmed = listEffectiveConfirmation(c, canonicalLogin, 70, false);
            List<String> outShineSeen = ConnectionsStateDAO.getInstance().listOutgoingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_SHINE_SEEN);
            List<String> inShineSeen = ConnectionsStateDAO.getInstance().listIncomingByRelTypeCanonical(c, canonicalLogin, MsgSubType.CONNECTION_SHINE_SEEN);

            LinkedHashSet<String> allLogins = new LinkedHashSet<>();
            allLogins.add(canonicalLogin);
            addAllLogins(allLogins, outFriends, inFriends, outCloseFriends, inCloseFriends, outContacts, inContacts, outFollows, inFollows,
                    outSpouses, inSpouses, outParents, inParents, outChildren, inChildren, outSiblings, inSiblings,
                    outKnownPersons, inKnownPersons, outOfficialAccounts, inOfficialAccounts, outShineConfirmed, inShineConfirmed, outShineSeen, inShineSeen);

            Map<String, UserMeta> metaByLogin = loadUserMeta(c, allLogins);
            List<String> spouseLogins = mergeUnique(outSpouses, inSpouses);
            List<String> parentLogins = confirmedRelatives(outParents, inChildren, outChildren, outSiblings, inParents, inSiblings);
            List<String> childLogins = confirmedRelatives(outChildren, inParents, outParents, outSiblings, inChildren, inSiblings);
            List<String> siblingLogins = confirmedRelatives(outSiblings, inSiblings, outParents, outChildren, inParents, inChildren);

            Net_GetUserConnectionsGraph_Response resp = new Net_GetUserConnectionsGraph_Response();
            resp.setOp(req.getOp());
            resp.setRequestId(req.getRequestId());
            resp.setStatus(WireCodes.Status.OK);
            resp.setLogin(canonicalLogin);
            resp.setOutFriends(outFriends);
            resp.setInFriends(inFriends);
            resp.setOutCloseFriends(outCloseFriends);
            resp.setInCloseFriends(inCloseFriends);
            resp.setOutContacts(outContacts);
            resp.setInContacts(inContacts);
            resp.setOutFollows(outFollows);
            resp.setInFollows(inFollows);
            resp.setOutSpouses(outSpouses);
            resp.setInSpouses(inSpouses);
            resp.setOutParents(outParents);
            resp.setInParents(inParents);
            resp.setOutChildren(outChildren);
            resp.setInChildren(inChildren);
            resp.setOutSiblings(outSiblings);
            resp.setInSiblings(inSiblings);
            resp.setOutKnownPersons(outKnownPersons);
            resp.setInKnownPersons(inKnownPersons);
            resp.setOutOfficialAccounts(outOfficialAccounts);
            resp.setInOfficialAccounts(inOfficialAccounts);
            resp.setOutShineConfirmed(outShineConfirmed);
            resp.setInShineConfirmed(inShineConfirmed);
            resp.setOutShineSeen(outShineSeen);
            resp.setInShineSeen(inShineSeen);
            resp.setParents(toRelativeItems(parentLogins, metaByLogin));
            resp.setChildren(toRelativeItems(childLogins, metaByLogin));
            resp.setSiblings(toRelativeItems(siblingLogins, metaByLogin));
            resp.setSpouses(toRelativeItems(spouseLogins, metaByLogin));
            Map<String, String> relationTypes = buildEffectiveRelationTypes(outContacts, outFriends, outCloseFriends);
            resp.setAllUsers(toUserMarkItems(allLogins, metaByLogin, relationTypes, outOfficialAccounts, outShineConfirmed));
            return resp;
        }
    }

    private List<String> listEffectiveConfirmation(Connection c, String login, int relType, boolean outgoing) throws Exception {
        String sql;
        if (relType == 80) {
            sql = outgoing ? """
                SELECT DISTINCT cs.to_login AS peer FROM effective_connections_state cs
                WHERE LOWER(cs.login)=LOWER(?) AND cs.rel_type=80
                  AND shine_can_confirm_primary(cs.login,cs.to_login)
                ORDER BY peer
                """ : """
                SELECT DISTINCT cs.login AS peer FROM effective_connections_state cs
                WHERE LOWER(cs.to_login)=LOWER(?) AND cs.rel_type=80
                  AND shine_can_confirm_primary(cs.login,cs.to_login)
                ORDER BY peer
                """;
        } else {
            sql = outgoing ? """
                SELECT DISTINCT cs.to_login AS peer FROM effective_connections_state cs
                WHERE LOWER(cs.login)=LOWER(?) AND cs.rel_type=70
                  AND shine_can_confirm_shine(cs.login,cs.to_login)
                ORDER BY peer
                """ : """
                SELECT DISTINCT cs.login AS peer FROM effective_connections_state cs
                WHERE LOWER(cs.to_login)=LOWER(?) AND cs.rel_type=70
                  AND shine_can_confirm_shine(cs.login,cs.to_login)
                ORDER BY peer
                """;
        }
        List<String> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) { while (rs.next()) out.add(rs.getString("peer")); }
        }
        return out;
    }

    private String findCanonicalLogin(Connection c, String loginAnyCase) throws Exception {
        String sql = "SELECT login FROM " + CurrentUsersSql.usersSubquery("su")
                + " WHERE LOWER(login) = LOWER(?) LIMIT 1";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, loginAnyCase);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("login") : null;
            }
        }
    }

    @SafeVarargs
    private final void addAllLogins(Set<String> target, List<String>... lists) {
        if (target == null || lists == null) return;
        for (List<String> list : lists) {
            if (list == null) continue;
            for (String login : list) {
                String clean = (login == null) ? "" : login.trim();
                if (!clean.isEmpty()) target.add(clean);
            }
        }
    }

    // Исходящие/входящие заявления остаются в API; действующие родственники —
    // только согласованные пары без противоречащего типа с любой стороны.
    @SafeVarargs
    private final List<String> confirmedRelatives(List<String> outgoing, List<String> incoming, List<String>... conflicts) {
        Set<String> matching = new LinkedHashSet<>();
        for (String login : incoming) matching.add(normKey(login));
        Set<String> conflicting = new LinkedHashSet<>();
        for (List<String> list : conflicts) for (String login : list) conflicting.add(normKey(login));
        Map<String, String> result = new LinkedHashMap<>();
        for (String login : outgoing) {
            String key = normKey(login);
            if (!key.isEmpty() && matching.contains(key) && !conflicting.contains(key)) result.putIfAbsent(key, login);
        }
        return new ArrayList<>(result.values());
    }

    private List<String> mergeUnique(List<String> first, List<String> second) {
        LinkedHashMap<String, String> byKey = new LinkedHashMap<>();
        addToMergeMap(byKey, first);
        addToMergeMap(byKey, second);
        return new ArrayList<>(byKey.values());
    }

    private void addToMergeMap(Map<String, String> target, List<String> source) {
        if (target == null || source == null) return;
        for (String login : source) {
            String clean = (login == null) ? "" : login.trim();
            if (clean.isEmpty()) continue;
            String key = normKey(clean);
            if (!target.containsKey(key)) target.put(key, clean);
        }
    }

    private String normKey(String login) {
        return String.valueOf(login == null ? "" : login).trim().toLowerCase();
    }

    private Map<String, UserMeta> loadUserMeta(Connection c, Set<String> logins) throws Exception {
        Map<String, UserMeta> out = new HashMap<>();
        if (logins == null || logins.isEmpty()) return out;
        String[] placeholders = new String[logins.size()];
        for (int i=0;i<placeholders.length;i++) placeholders[i]="?";
        String sql = """
            SELECT su.login,
                   COALESCE(ups.first_name,'') first_name,
                   COALESCE(ups.last_name,'') last_name,
                   ups.account_role, ups.shine_status, COALESCE(ups.ava_ar,'') avatar_value,
                   COALESCE(ust.primary_confirmations_received_count,0) primary_confirmations_count,
                   COALESCE(ust.shine_confirmations_received_count,0) shine_confirmations_count
            FROM %s
            LEFT JOIN user_profile_state ups ON LOWER(ups.login)=LOWER(su.login)
            LEFT JOIN user_stats_state ust ON LOWER(ust.login)=LOWER(su.login)
            WHERE LOWER(su.login) IN (%s)
            GROUP BY su.login, ups.first_name, ups.last_name, ups.account_role, ups.shine_status, ups.ava_ar,
                     ust.primary_confirmations_received_count, ust.shine_confirmations_received_count
            ORDER BY su.login
            """.formatted(CurrentUsersSql.usersSubquery("su"), String.join(", ", placeholders));
        try(PreparedStatement ps=c.prepareStatement(sql)){
            int i=1; for(String login:logins) ps.setString(i++,normKey(login));
            try(ResultSet rs=ps.executeQuery()){while(rs.next()){
                String login=rs.getString("login"); if(login==null||login.isBlank()) continue;
                UserMeta meta=new UserMeta(); meta.firstName=rs.getString("first_name"); meta.lastName=rs.getString("last_name");
                meta.accountRole=rs.getString("account_role"); meta.shineStatus=rs.getString("shine_status");
                meta.official="primary".equals(meta.accountRole); meta.shine="shining".equals(meta.shineStatus);
                meta.primaryConfirmationsCount=rs.getInt("primary_confirmations_count"); meta.shineConfirmationsCount=rs.getInt("shine_confirmations_count");
                meta.avatarValue=String.valueOf(rs.getString("avatar_value") == null ? "" : rs.getString("avatar_value")); out.put(normKey(login),meta);
            }}
        }
        return out;
    }

    private Map<String,String> buildEffectiveRelationTypes(List<String> contacts,List<String> friends,List<String> closeFriends){
        Map<String,String> out=new HashMap<>();
        if(contacts!=null) for(String v:contacts) out.put(normKey(v),"contact");
        if(friends!=null) for(String v:friends) out.put(normKey(v),"friend");
        if(closeFriends!=null) for(String v:closeFriends) out.put(normKey(v),"close_friend");
        return out;
    }

    private boolean listContainsLogin(List<String> list, String login) {
        if (list == null || login == null) return false;
        String key = normKey(login);
        for (String value : list) if (key.equals(normKey(value))) return true;
        return false;
    }

    private boolean parseToggle(String rawValue) {
        String v = String.valueOf(rawValue == null ? "" : rawValue).trim().toLowerCase();
        return "1".equals(v) || "yes".equals(v) || "true".equals(v) || "on".equals(v);
    }

    private String extractArAvatarTxId(String rawValue) {
        String value = String.valueOf(rawValue == null ? "" : rawValue).trim();
        if (value.isEmpty()) return null;
        var tokenMatch = AVATAR_AR_TOKEN_PATTERN.matcher(value);
        String txId = tokenMatch.find() ? String.valueOf(tokenMatch.group(1)).trim() : "";
        // fallback для старых/кривых значений без запятых: "SHA256:...AR:<txid>"
        if (txId.isEmpty()) {
            int idx = value.indexOf("AR:");
            if (idx >= 0) {
                int start = idx + 3;
                int end = value.indexOf(',', start);
                txId = (end >= 0 ? value.substring(start, end) : value.substring(start)).trim();
            }
        }
        if (!AR_TX_ID_PATTERN.matcher(txId).matches()) return null;
        return txId;
    }

    private Net_GetUserConnectionsGraph_Response.AvatarItem makeAvatarItem(String avatarValue) {
        AvatarValueParser.Parsed parsed = AvatarValueParser.parse(avatarValue);
        if (!parsed.ok()) return null;
        Net_GetUserConnectionsGraph_Response.AvatarItem avatar = new Net_GetUserConnectionsGraph_Response.AvatarItem();
        avatar.setAr(parsed.ar());
        avatar.setPr(parsed.pr());
        return avatar;
    }

    private List<Net_GetUserConnectionsGraph_Response.RelativeItem> toRelativeItems(
            List<String> logins,
            Map<String, UserMeta> metaByLogin
    ) {
        List<Net_GetUserConnectionsGraph_Response.RelativeItem> items = new ArrayList<>();
        if (logins == null) return items;
        for (String login : logins) {
            String clean = (login == null) ? "" : login.trim();
            if (clean.isEmpty()) continue;
            UserMeta meta = metaByLogin.get(normKey(clean));

            Net_GetUserConnectionsGraph_Response.RelativeItem it = new Net_GetUserConnectionsGraph_Response.RelativeItem();
            it.setLogin(clean);
            it.setAvatar(makeAvatarItem(meta == null ? null : meta.avatarValue));
            items.add(it);
        }
        return items;
    }

    private List<Net_GetUserConnectionsGraph_Response.UserMarkItem> toUserMarkItems(
            Set<String> logins,
            Map<String, UserMeta> metaByLogin,
            Map<String, String> relationTypes,
            List<String> primaryConfirmedLogins,
            List<String> shineConfirmedLogins
    ) {
        List<Net_GetUserConnectionsGraph_Response.UserMarkItem> items = new ArrayList<>();
        if (logins == null) return items;

        for (String login : logins) {
            String clean = (login == null) ? "" : login.trim();
            if (clean.isEmpty()) continue;

            UserMeta meta = metaByLogin.get(normKey(clean));
            boolean official = meta != null && meta.official;
            boolean shine = meta != null && meta.shine;

            Net_GetUserConnectionsGraph_Response.UserMarkItem it = new Net_GetUserConnectionsGraph_Response.UserMarkItem();
            it.setLogin(clean);
            it.setFirstName(meta == null ? "" : meta.firstName);
            it.setLastName(meta == null ? "" : meta.lastName);
            it.setAccountRole(meta == null ? null : meta.accountRole);
            it.setShineStatus(meta == null ? null : meta.shineStatus);
            it.setRelationType(relationTypes == null ? "none" : relationTypes.getOrDefault(normKey(clean), "none"));
            it.setPrimaryConfirmed(listContainsLogin(primaryConfirmedLogins, clean));
            it.setShineConfirmed(listContainsLogin(shineConfirmedLogins, clean));
            it.setPrimaryConfirmationsCount(meta == null ? 0 : meta.primaryConfirmationsCount);
            it.setShineConfirmationsCount(meta == null ? 0 : meta.shineConfirmationsCount);
            it.setOfficial(official);
            it.setShine(shine);
            it.setOfficialLabel(official ? "официальный" : "неофициальный");
            it.setShineLabel(shine ? "сияющий" : "несияющий");
            it.setAvatar(makeAvatarItem(meta == null ? null : meta.avatarValue));
            items.add(it);
        }
        return items;
    }

    private static final class UserMeta {
        private String firstName = "";
        private String lastName = "";
        private String accountRole = null;
        private String shineStatus = null;
        private int primaryConfirmationsCount = 0;
        private int shineConfirmationsCount = 0;
        private boolean official = false;
        private boolean shine = false;
        private String avatarValue = "";
    }
}
