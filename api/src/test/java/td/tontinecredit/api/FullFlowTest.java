package td.tontinecredit.api;

import static org.junit.jupiter.api.Assertions.fail;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import td.tontinecredit.api.anomaly.AnomalyParameters;
import td.tontinecredit.api.service.ScorePdfRenderer;
import td.tontinecredit.api.security.Totp;
import td.tontinecredit.api.service.SmsService;

/**
 * One test that walks the whole product with data it creates itself.
 * Run it with run-tests.bat (it needs -Dfullflow=true, so a normal "mvnw test" skips it).
 */
@EnabledIfSystemProperty(named = "fullflow", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("dev")
class FullFlowTest {

    // ------------------------------------------------------------ SMS capture
    /** Every SMS the app "sends" lands here, so the test can read the codes. */
    static final List<String[]> SMS = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class CaptureSms {
        @Bean
        @Primary
        SmsService capturingSms() {
            return (phone, message) -> SMS.add(new String[] {phone, message});
        }
    }

    @Autowired Environment env;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired AnomalyParameters anomalyParameters;
    @MockitoSpyBean ScorePdfRenderer pdfRenderer;      // lets the test read the secret link printed in the PDF

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private int checks = 0;

    // ------------------------------------------------------------ state shared by the steps
    static class Mem {
        String name, phone, nationalId, token, id;
        final String password = "Flow#2026pass";
    }

    private String adminToken;
    private final Mem[] m = new Mem[5];            // m[0]=manager, m[1]=treasurer, m[2]=secretary
    private String groupId;
    private Mem[] order;                           // rotation order = recipient of cycle 1, 2, 3...

    // ================================================================= THE TEST

    @Test
    void fullFlow() {
        part1();
        part2();
        System.out.println("\n=== FULL FLOW: " + checks + " checks passed ===");
    }

    // ================================================================= PART 1

    private void part1() {
        adminTwoFactor();
        registerMembers();
        buildGroup();
        runCycles(3);
        checkScores();
    }

    // ---------------------------------------------------------------- admin + 2FA

    private void adminTwoFactor() {
        step("Admin: created from scratch, then 2FA");
        String email = "flow-" + UUID.randomUUID().toString().substring(0, 8) + "@test.td";
        String pass = "Admin#Flow2026";
        jdbc.update("INSERT INTO admin (id, full_name, email, password_hash, role) VALUES (gen_random_uuid(), ?, ?, ?, 'admin')",
                "Flow Test Admin", email, encoder.encode(pass));

        R r = call("POST", "/auth/admin/login", null, j("email", email, "password", pass));
        must("admin login answers 200", r, 200);
        ok("first login asks for 2FA enrolment (got: " + r.body + ")", "2fa_setup_required".equals(r.s("status")));
        String challenge = r.s("challengeId");

        r = call("POST", "/auth/admin/2fa/setup", null, j("challengeId", challenge));
        must("2FA setup returns a secret", r, 200);
        String secret = r.s("secret");
        ok("secret is not empty", secret != null && secret.length() >= 16);

        long step = Totp.stepAt(System.currentTimeMillis());
        r = call("POST", "/auth/admin/2fa/setup/confirm", null,
                j("challengeId", challenge, "code", Totp.code(secret, step)));
        must("2FA setup confirmed with a real TOTP code", r, 200);
        ok("8 recovery codes are shown once", MiniJson.size(r.json(), "recoveryCodes") == 8);
        ok("enrolment also logs the admin in", r.s("login.accessToken") != null);

        r = call("POST", "/auth/admin/login", null, j("email", email, "password", pass));
        ok("second login asks for the code", "2fa_required".equals(r.s("status")));
        challenge = r.s("challengeId");

        r = call("POST", "/auth/admin/2fa/verify", null, j("challengeId", challenge, "code", Totp.code(secret, step)));
        ok("replaying the code already used is refused", r.status != 200);
        r = call("POST", "/auth/admin/2fa/verify", null, j("challengeId", challenge, "code", "000000"));
        ok("a wrong code is refused", r.status != 200);

        r = call("POST", "/auth/admin/2fa/verify", null, j("challengeId", challenge, "code", Totp.code(secret, step + 1)));
        must("the next valid code is accepted", r, 200);
        adminToken = r.s("accessToken");
        ok("admin received an access token", adminToken != null);

        must("admin token opens an admin route", call("GET", "/admin/groups/pending", adminToken, null), 200);
    }

    // ---------------------------------------------------------------- members

    private void registerMembers() {
        step("Members: five fresh accounts (OTP read from the captured SMS)");
        String[] names = {"Manager Un", "Tresorier Deux", "Secretaire Trois", "Membre Quatre", "Membre Cinq"};
        for (int i = 0; i < 5; i++) {
            m[i] = new Mem();
            m[i].name = names[i];
            m[i].phone = randomPhone();
            m[i].nationalId = "FL" + ThreadLocalRandom.current().nextLong(10_000_000_000L, 99_999_999_999L);
        }
        // m[4] registers later, after the manager has invited his phone number
        for (int i = 0; i < 4; i++) register(m[i], i);
        System.out.println("   4 members registered; the 5th is still unknown to the platform");
    }

    private void register(Mem x, int i) {
        must("request OTP for " + x.name, call("POST", "/auth/register/request-otp", null, j("phoneNumber", x.phone)), 200);
        String otp = lastCode(x.phone);
        ok("an OTP SMS was captured for " + x.name, otp != null);
        R r = call("POST", "/auth/register", null, j("fullName", x.name, "nationalId", x.nationalId,
                "phoneNumber", x.phone, "otp", otp, "password", x.password, "dateOfBirth", "1995-05-05",
                "region", "Moundou", "deviceFingerprint", "flow-device-" + UUID.randomUUID()));
        ok("register " + x.name + " (got " + r.status + ")", r.status == 200 || r.status == 201);
        r = call("POST", "/auth/login", null, j("phoneNumber", x.phone, "password", x.password));
        must("login " + x.name, r, 200);
        x.token = r.s("accessToken");
        r = call("GET", "/members/me", x.token, null);
        must("profile of " + x.name, r, 200);
        x.id = r.s("id");
    }

    // ---------------------------------------------------------------- group

    private void buildGroup() {
        step("Group: create, invite (including an unregistered phone), roles, rotation, approval, activation");
        R r = call("POST", "/groups", m[0].token, j("name", "Flow " + UUID.randomUUID().toString().substring(0, 5),
                "contributionAmount", 10000, "frequency", "weekly", "maxMembers", 5));
        ok("manager creates the group (got " + r.status + ")", r.status == 200 || r.status == 201);
        groupId = r.s("id");
        ok("group has an id", groupId != null);

        for (int i = 1; i <= 3; i++) {
            ok("invite " + m[i].name, ok2xx(call("POST", "/groups/" + groupId + "/invitations", m[0].token, j("phoneNumber", m[i].phone))));
        }
        // 13c: this phone has no account yet
        ok("invite a phone that has no account", ok2xx(call("POST", "/groups/" + groupId + "/invitations", m[0].token, j("phoneNumber", m[4].phone))));
        r = call("GET", "/groups/" + groupId + "/invitations/pending", m[0].token, null);
        must("manager sees the waiting list", r, 200);
        ok("one invitation is waiting", MiniJson.size(r.json(), "") == 1);
        ok("the waiting list never shows the full phone number", !r.body.contains(m[4].phone));

        for (int i = 1; i <= 3; i++) {
            must(m[i].name + " accepts", call("POST", "/groups/" + groupId + "/invitations/accept", m[i].token, null), 200);
        }

        register(m[4], 4);                                         // the invited phone now registers
        r = call("GET", "/groups/" + groupId + "/invitations/pending", m[0].token, null);
        ok("after registering, the waiting list is empty", MiniJson.size(r.json(), "") == 0);
        r = call("GET", "/groups/invitations", m[4].token, null);
        ok("the new member finds the invitation waiting for him", MiniJson.size(r.json(), "") == 1);
        must("member 5 accepts", call("POST", "/groups/" + groupId + "/invitations/accept", m[4].token, null), 200);

        r = call("GET", "/groups/" + groupId + "/members", m[0].token, null);
        must("members list", r, 200);
        int accepted = 0;
        for (int i = 0; i < MiniJson.size(r.json(), ""); i++) {
            if ("accepted".equals(MiniJson.str(r.json(), i + ".status"))) accepted++;
        }
        ok("five accepted members (got " + accepted + ")", accepted == 5);

        must("roles: treasurer and secretary", call("PUT", "/groups/" + groupId + "/roles", m[0].token,
                j("treasurerId", m[1].id, "secretaryId", m[2].id)), 200);

        order = new Mem[] {m[3], m[4], m[1], m[0], m[2]};          // cycle 1 pays m[3], cycle 2 m[4], cycle 3 the treasurer
        List<String> ids = new ArrayList<>();
        for (Mem x : order) ids.add(x.id);
        must("rotation order", call("PUT", "/groups/" + groupId + "/rotation", m[0].token, j("memberIds", ids)), 200);

        // the lender view only counts groups at least 3 months old
        jdbc.update("UPDATE tontine_group SET created_at = now() - interval '4 months' WHERE id = ?::uuid", groupId);

        must("admin approves the group", call("POST", "/admin/groups/" + groupId + "/approve", adminToken,
                j("note", "Test flow approval")), 200);
        r = call("POST", "/groups/" + groupId + "/activate", m[0].token,
                j("firstCycleDate", LocalDate.now().plusDays(7).toString()));
        ok("manager activates the group (got " + r.status + ")", ok2xx(r));

        r = call("GET", "/groups/" + groupId + "/cycles", m[0].token, null);
        must("cycles list", r, 200);
        ok("5 cycles were created", MiniJson.size(r.json(), "") == 5);
        ok("cycle 1 is active", "active".equals(MiniJson.str(r.json(), "0.status")));
    }

    // ---------------------------------------------------------------- cycles

    private void runCycles(int count) {
        for (int n = 1; n <= count; n++) {
            step("Cycle " + n + ": contributions, payout, confirmations");
            Mem recipient = order[n - 1];
            Mem treasurer = m[1], manager = m[0];

            for (Mem payer : m) {
                Mem recorder = (payer == treasurer) ? manager : treasurer;    // nobody records his own payment
                String base = "/groups/" + groupId + "/cycles/" + n + "/contributions";

                if (n == 1 && payer == m[2]) {
                    // one partial payment, completed by a second one
                    R r = call("POST", base, recorder.token, j("memberId", payer.id, "amount", 4000));
                    must("partial payment of 4000 recorded", r, 200);
                    confirmLast(r, payer, n);
                    r = call("POST", base, recorder.token, j("memberId", payer.id));
                    must("the rest is recorded (default = remaining)", r, 200);
                    confirmLast(r, payer, n);
                    ok("partial + rest = 10000 recorded", MiniJson.num(r.json(), "paidAmount") != null
                            && MiniJson.num(r.json(), "paidAmount") == 10000.0);
                } else if (n == 1 && payer == m[4]) {
                    // a payment recorded by mistake, voided, then recorded properly
                    R r = call("POST", base, recorder.token, j("memberId", payer.id));
                    must("a payment is recorded", r, 200);
                    String pid = r.s("payments.-1.id");
                    must("the recorder voids it", call("POST", "/groups/" + groupId + "/cycles/" + n + "/payments/" + pid + "/void",
                            recorder.token, j("reason", "Erreur de saisie")), 200);
                    r = call("POST", base, recorder.token, j("memberId", payer.id));
                    must("it is recorded again", r, 200);
                    confirmLast(r, payer, n);
                } else {
                    R r = call("POST", base, recorder.token, j("memberId", payer.id));
                    must(payer.name + " pays", r, 200);
                    confirmLast(r, payer, n);
                }
            }

            // payout: the treasurer records it, unless the treasurer is the recipient
            Mem recorder = (recipient == treasurer) ? manager : treasurer;
            String po = "/groups/" + groupId + "/cycles/" + n + "/payout";
            R r = call("POST", po, recorder.token, j("amount", 50000));
            must("payout of 50000 recorded for " + recipient.name, r, 200);
            must("recipient confirms receiving the money",
                    call("POST", po + "/recipient-response", recipient.token, j("confirmed", true)), 200);

            String status = null;
            for (Mem w : m) {
                if (w == recipient || w == recorder) continue;
                r = call("POST", po + "/witness-response", w.token, j("confirmed", true));
                must(w.name + " confirms as witness", r, 200);
                status = r.s("status");
                if ("completed".equals(status)) break;
            }
            ok("payout is completed once enough witnesses agree (status: " + status + ")", "completed".equals(status));

            r = call("GET", "/groups/" + groupId + "/cycles", m[0].token, null);
            ok("cycle " + n + " is completed", "completed".equals(MiniJson.str(r.json(), (n - 1) + ".status")));
            ok("cycle " + (n + 1) + " is now active", "active".equals(MiniJson.str(r.json(), n + ".status")));
        }
    }

    private void confirmLast(R contribution, Mem payer, int cycle) {
        String pid = contribution.s("payments.-1.id");
        ok("a payment id came back", pid != null);
        must(payer.name + " confirms his payment", call("POST",
                "/groups/" + groupId + "/cycles/" + cycle + "/payments/" + pid + "/confirm",
                payer.token, null), 200);
    }

    // ---------------------------------------------------------------- score

    private void checkScores() {
        step("Score: after 3 completed cycles");
        for (Mem x : m) {
            R r = call("GET", "/members/me/score", x.token, null);
            must("score of " + x.name, r, 200);
            Double s = MiniJson.num(r.json(), "score");
            Double q = MiniJson.num(r.json(), "qualifyingCycles");
            System.out.println("   " + x.name + ": score=" + (s == null ? "null" : s.intValue())
                    + " band=" + r.s("band") + " confidence=" + r.s("confidence") + " qualifyingCycles=" + q);
            ok(x.name + " has a score between 300 and 850", s != null && s >= 300 && s <= 850);
            ok(x.name + " has 3 qualifying cycles", q != null && q == 3.0);
        }
        Integer stored = jdbc.queryForObject("SELECT credit_score FROM member WHERE id = ?::uuid", Integer.class, m[3].id);
        ok("the score is also stored on the member row", stored != null && stored >= 300);
    }


    // ================================================================= PART 2

    private String swapId, disputeId, mfiId, mfiToken, reportId, reportToken;
    private Integer treasurerScoreBefore;

    private void part2() {
        treasurerVotes();
        swapCycles();
        cycleFourWithDispute();
        lenderFlow();
        reportFlow();
        anomalyFlow();
        suspendLender();
        backendExtras();
    }

    // ---------------------------------------------------------------- treasurer vote

    private void treasurerVotes() {
        step("Treasurer vote: propose, cancel, reject, approve, and back again");
        String base = "/groups/" + groupId + "/treasurer-votes";
        Mem manager = m[0], treasurer = m[1], secretary = m[2], nominee = m[3], other = m[4];

        R r = call("POST", base, treasurer.token, j("newTreasurerId", nominee.id, "reason", "Test de remplacement"));
        ok("only the manager can propose (got " + r.status + ")", r.status == 403 && r.body.contains("NOT_GROUP_MANAGER"));
        r = call("POST", base, manager.token, j("newTreasurerId", secretary.id, "reason", "Test de remplacement"));
        ok("the secretary cannot become treasurer (got " + r.status + ")", r.status == 409 && r.body.contains("ROLE_CONFLICT"));
        r = call("POST", base, manager.token, j("newTreasurerId", treasurer.id, "reason", "Test de remplacement"));
        ok("the current treasurer cannot be proposed (got " + r.status + ")", r.status == 409 && r.body.contains("ALREADY_TREASURER"));

        // propose then cancel
        r = call("POST", base, manager.token, j("newTreasurerId", nominee.id, "reason", "Premiere proposition"));
        must("manager proposes " + nominee.name, r, 200);
        String voteId = r.s("id");
        ok("3 voters, 2 needed", MiniJson.num(r.json(), "voters") == 3.0 && MiniJson.num(r.json(), "needed") == 2.0);
        r = call("POST", base, manager.token, j("newTreasurerId", other.id, "reason", "Deuxieme proposition"));
        ok("a second open vote is refused (got " + r.status + ")", r.status == 409 && r.body.contains("VOTE_ALREADY_OPEN"));
        r = call("POST", base + "/" + voteId + "/ballot", treasurer.token, j("approve", false));
        ok("the treasurer being replaced cannot vote (got " + r.status + ")", r.status == 403);
        r = call("POST", base + "/" + voteId + "/ballot", nominee.token, j("approve", true));
        ok("the nominee cannot vote (got " + r.status + ")", r.status == 403);
        must("manager cancels", call("POST", base + "/" + voteId + "/cancel", manager.token, null), 200);

        // propose again, the group rejects
        r = call("POST", base, manager.token, j("newTreasurerId", nominee.id, "reason", "Deuxieme essai"));
        must("manager proposes again", r, 200);
        voteId = r.s("id");
        r = call("POST", base + "/" + voteId + "/ballot", manager.token, j("approve", false));
        must("manager votes no", r, 200);
        ok("still open after one no", "open".equals(r.s("status")));
        r = call("POST", base + "/" + voteId + "/ballot", secretary.token, j("approve", false));
        must("secretary votes no", r, 200);
        ok("two no out of three: rejected", "rejected".equals(r.s("status")));
        r = call("POST", base + "/" + voteId + "/ballot", other.token, j("approve", true));
        ok("voting on a closed vote is refused (got " + r.status + ")", r.status == 409 && r.body.contains("VOTE_CLOSED"));

        // propose again, the group approves
        r = call("POST", base, manager.token, j("newTreasurerId", nominee.id, "reason", "Troisieme essai"));
        must("manager proposes a third time", r, 200);
        voteId = r.s("id");
        must("manager votes yes", call("POST", base + "/" + voteId + "/ballot", manager.token, j("approve", true)), 200);
        r = call("POST", base + "/" + voteId + "/ballot", other.token, j("approve", true));
        must("member 5 votes yes", r, 200);
        ok("two yes out of three: approved", "approved".equals(r.s("status")));
        String now = jdbc.queryForObject("SELECT treasurer_id::text FROM tontine_group WHERE id = ?::uuid", String.class, groupId);
        ok("the group now has the new treasurer", nominee.id.equals(now));
        Boolean was = jdbc.queryForObject("SELECT has_been_treasurer FROM group_membership WHERE group_id = ?::uuid AND member_id = ?::uuid",
                Boolean.class, groupId, nominee.id);
        ok("the new treasurer is marked as having been treasurer", Boolean.TRUE.equals(was));

        // put the original treasurer back, so the rest of the test keeps working
        r = call("POST", base, manager.token, j("newTreasurerId", treasurer.id, "reason", "Retour au tresorier initial"));
        must("manager proposes the original treasurer back", r, 200);
        voteId = r.s("id");
        must("secretary votes yes", call("POST", base + "/" + voteId + "/ballot", secretary.token, j("approve", true)), 200);
        r = call("POST", base + "/" + voteId + "/ballot", other.token, j("approve", true));
        ok("approved again", "approved".equals(r.s("status")));
        now = jdbc.queryForObject("SELECT treasurer_id::text FROM tontine_group WHERE id = ?::uuid", String.class, groupId);
        ok("the original treasurer is back", treasurer.id.equals(now));

        r = call("GET", base, other.token, null);
        must("a member reads the vote history", r, 200);
        ok("history shows 4 votes", MiniJson.size(r.json(), "") == 4);
    }

    // ---------------------------------------------------------------- swap

    private void swapCycles() {
        step("Swap: cycles 4 and 5 exchange their recipients");
        R r = call("POST", "/groups/" + groupId + "/swaps", m[0].token,
                j("cycleNumberA", 4, "cycleNumberB", 5, "reason", "Besoin urgent du manager"));
        ok("manager proposes a swap (got " + r.status + ")", ok2xx(r));
        swapId = r.s("id");
        ok("swap has an id", swapId != null);
        String path = "/groups/" + groupId + "/swaps/" + swapId;
        r = call("POST", path + "/accept", m[2].token, null);
        must("the other member accepts", r, 200);
        if ("pending".equals(r.s("status"))) {
            r = call("POST", path + "/accept", m[0].token, null);
            must("the proposer accepts too", r, 200);
        }
        System.out.println("   swap status: " + r.s("status"));
        ok("the swap is no longer pending", !"pending".equals(r.s("status")));
    }

    // ---------------------------------------------------------------- cycle 4, disputed payout

    private void cycleFourWithDispute() {
        step("Cycle 4: the recipient (after the swap) disputes the payout");
        Mem treasurer = m[1], manager = m[0], recipient = m[2];

        R r = call("GET", "/members/me/score", treasurer.token, null);
        treasurerScoreBefore = (int) Math.round(MiniJson.num(r.json(), "score"));
        System.out.println("   treasurer score before the dispute: " + treasurerScoreBefore);

        for (Mem payer : m) {
            Mem recorder = (payer == treasurer) ? manager : treasurer;
            r = call("POST", "/groups/" + groupId + "/cycles/4/contributions", recorder.token, j("memberId", payer.id));
            must(payer.name + " pays cycle 4", r, 200);
            String pid = r.s("payments.-1.id");
            must(payer.name + " confirms", call("POST", "/groups/" + groupId + "/cycles/4/payments/" + pid + "/confirm",
                    payer.token, null), 200);
        }
        String po = "/groups/" + groupId + "/cycles/4/payout";
        r = call("POST", po, treasurer.token, j("amount", 50000));
        must("treasurer records the payout (so the recipient is the swapped member)", r, 200);

        r = call("POST", po + "/recipient-response", recipient.token,
                j("confirmed", false, "reason", "Je n'ai pas recu la totalite du montant."));
        must("recipient says he did NOT receive the money", r, 200);
        System.out.println("   payout status: " + r.s("status"));

        r = call("POST", po + "/dispute/statement", treasurer.token,
                j("statement", "J'ai remis la totalite du montant au beneficiaire."));
        ok("treasurer gives his statement (got " + r.status + ")", ok2xx(r));

        r = call("GET", "/admin/disputes?status=open&size=100", adminToken, null);
        must("admin lists open disputes", r, 200);
        for (int i = 0; i < MiniJson.size(r.json(), "data"); i++) {
            if ("4".equals(MiniJson.str(r.json(), "data." + i + ".cycleNumber").replace(".0", ""))
                    && "Secretaire Trois".equals(MiniJson.str(r.json(), "data." + i + ".recipientName"))) {
                disputeId = MiniJson.str(r.json(), "data." + i + ".id");
            }
        }
        ok("our dispute is in the admin list", disputeId != null);
        must("admin opens the dispute", call("GET", "/admin/disputes/" + disputeId, adminToken, null), 200);
        must("admin resolves it as a treasurer error", call("POST", "/admin/disputes/" + disputeId + "/resolve",
                adminToken, j("resolutionType", "treasurer_error", "note", "Erreur du tresorier, test automatique.")), 200);

        r = call("GET", "/members/me/score", treasurer.token, null);
        int after = (int) Math.round(MiniJson.num(r.json(), "score"));
        System.out.println("   treasurer score after the penalty: " + after);
        ok("the penalty did not raise the treasurer's score", after <= treasurerScoreBefore);
    }

    // ---------------------------------------------------------------- steps 14-19: vouching, penalty, board

    private void backendExtras() {
        step("Settings: the admin-verification switch (Super Admin only)");
        String superToken = superAdminToken();
        R r = call("GET", "/admin/settings/group-verification", superToken, null);
        must("super admin reads the switch", r, 200);
        must("super admin turns it off", call("PUT", "/admin/settings/group-verification", superToken, j("enabled", false)), 200);
        must("super admin turns it back on", call("PUT", "/admin/settings/group-verification", superToken, j("enabled", true)), 200);
        ok("a normal admin cannot touch the switch",
                call("PUT", "/admin/settings/group-verification", adminToken, j("enabled", false)).status == 403);
        ok("a member cannot touch the switch",
                call("PUT", "/admin/settings/group-verification", m[0].token, j("enabled", false)).status == 403);

        // ---- upgrade path: the admin-verified group of part 1 gets an organic voucher
        step("Vouching: an admin-verified group upgrades to an organic voucher (m[3] has 3 cycles)");
        r = call("POST", "/groups/" + groupId + "/vouching", m[0].token, j("voucherId", m[3].id));
        ok("manager proposes m[3] as voucher for group 1 (got " + r.status + ")", ok2xx(r));
        must("voucher accepts", call("POST", "/groups/" + groupId + "/vouching/respond", m[3].token, j("accept", true)), 200);
        ok("group 1 is now organic with m[3] as voucher",
                "organic".equals(jdbc.queryForObject("SELECT vouching_type FROM tontine_group WHERE id = ?::uuid", String.class, groupId))
                && m[3].id.equals(jdbc.queryForObject("SELECT voucher_id::text FROM tontine_group WHERE id = ?::uuid", String.class, groupId)));

        // ---- a brand new group that never needs the admin
        step("Group 2: organic vouching end to end, no admin approval");
        Mem g2m = m[1], g2t = m[0], g2s = m[2], plain = m[3];     // manager, treasurer, secretary, plain member (the voucher)
        r = call("POST", "/groups", g2m.token, j("name", "Organic " + UUID.randomUUID().toString().substring(0, 5),
                "contributionAmount", 10000, "frequency", "weekly", "maxMembers", 5));
        ok("manager creates group 2 (got " + r.status + ")", ok2xx(r));
        String g2 = r.s("id");
        for (Mem x : new Mem[] {g2t, g2s, plain}) {
            ok("invite " + x.name, ok2xx(call("POST", "/groups/" + g2 + "/invitations", g2m.token, j("phoneNumber", x.phone))));
            must(x.name + " accepts", call("POST", "/groups/" + g2 + "/invitations/accept", x.token, null), 200);
        }
        must("roles", call("PUT", "/groups/" + g2 + "/roles", g2m.token,
                j("treasurerId", g2t.id, "secretaryId", g2s.id)), 200);
        must("rotation (the secretary receives cycle 1)", call("PUT", "/groups/" + g2 + "/rotation", g2m.token,
                j("memberIds", List.of(g2s.id, g2t.id, g2m.id, plain.id))), 200);

        ok("a group cannot activate without any approval",
                call("POST", "/groups/" + g2 + "/activate", g2m.token,
                        j("firstCycleDate", LocalDate.now().plusDays(7).toString())).status == 409);

        ok("the manager cannot vouch for his own group",
                call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", g2m.id)).status == 400);
        ok("a stranger cannot be the voucher",
                call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", m[4].id)).status == 400);
        ok("a member cannot propose a voucher",
                call("POST", "/groups/" + g2 + "/vouching", plain.token, j("voucherId", g2s.id)).status == 403);
        ok("an outsider cannot see the vouching status",
                call("GET", "/groups/" + g2 + "/vouching", m[4].token, null).status == 404);

        jdbc.update("UPDATE member SET is_flagged = true WHERE id = ?::uuid", g2s.id);
        ok("a flagged member cannot vouch",
                call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", g2s.id)).status == 409);
        jdbc.update("UPDATE member SET is_flagged = false WHERE id = ?::uuid", g2s.id);

        r = call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", plain.id));
        ok("manager proposes the plain member (got " + r.status + ")", ok2xx(r));
        ok("a second proposal while one is open is refused",
                call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", plain.id)).status == 409);
        ok("someone else cannot answer for the voucher",
                call("POST", "/groups/" + g2 + "/vouching/respond", g2s.token, j("accept", true)).status == 404);
        r = call("POST", "/groups/" + g2 + "/vouching/respond", plain.token, j("accept", false));
        must("the voucher declines", r, 200);
        ok("status is declined", "declined".equals(r.s("status")));
        must("manager proposes again", call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", plain.id)), 200);
        r = call("POST", "/groups/" + g2 + "/vouching/respond", plain.token, j("accept", true));
        must("the voucher accepts", r, 200);
        ok("group 2 is organic", "organic".equals(r.s("groupVouching")));
        ok("a second voucher is refused",
                call("POST", "/groups/" + g2 + "/vouching", g2m.token, j("voucherId", g2s.id)).status == 409);
        ok("admin approval is refused on a vouched group",
                call("POST", "/admin/groups/" + g2 + "/approve", adminToken, j("note", "should not work")).status == 409);

        r = call("POST", "/groups/" + g2 + "/activate", g2m.token,
                j("firstCycleDate", LocalDate.now().plusDays(7).toString()));
        ok("group 2 activates with no admin involved (got " + r.status + ")", ok2xx(r));

        // ---- announcement board
        step("Announcements: who can post, retract, and the database guard");
        r = call("POST", "/groups/" + g2 + "/announcements", g2m.token,
                j("title", "Reunion samedi", "body", "Chez le tresorier a 15h.", "notify", true));
        ok("manager posts (got " + r.status + ")", ok2xx(r));
        String annId = r.s("id");
        ok("treasurer posts", ok2xx(call("POST", "/groups/" + g2 + "/announcements", g2t.token,
                j("title", "Rappel", "body", "Apportez vos cotisations.", "notify", false))));
        ok("secretary posts", ok2xx(call("POST", "/groups/" + g2 + "/announcements", g2s.token,
                j("title", "Compte rendu", "body", "Le compte rendu est pret.", "notify", false))));
        ok("a plain member cannot post",
                call("POST", "/groups/" + g2 + "/announcements", plain.token, j("title", "x", "body", "y", "notify", false)).status == 403);
        ok("an outsider gets 404",
                call("GET", "/groups/" + g2 + "/announcements", m[4].token, null).status == 404);
        ok("a blank title is refused",
                call("POST", "/groups/" + g2 + "/announcements", g2m.token, j("title", "   ", "body", "y", "notify", false)).status == 400);
        r = call("GET", "/groups/" + g2 + "/announcements", plain.token, null);
        must("a plain member reads the board", r, 200);
        ok("three posts, newest first", MiniJson.size(r.json(), "data") == 3
                && "Compte rendu".equals(MiniJson.str(r.json(), "data.0.title")));
        ok("the notified post sent an SMS to the plain member",
                SMS.stream().anyMatch(s -> s[0].equals(plain.phone) && s[1].contains("Reunion samedi")));

        ok("the secretary cannot retract the manager's post",
                call("POST", "/groups/" + g2 + "/announcements/" + annId + "/retract", g2s.token, null).status == 403);
        r = call("POST", "/groups/" + g2 + "/announcements/" + annId + "/retract", g2m.token, null);
        must("the author retracts", r, 200);
        ok("a retracted post hides its text", r.s("body") == null);
        ok("retracting twice is refused",
                call("POST", "/groups/" + g2 + "/announcements/" + annId + "/retract", g2m.token, null).status == 409);
        boolean rewritten = true;
        try {
            jdbc.update("UPDATE announcement SET body = 'edited' WHERE group_id = ?::uuid", g2);
        } catch (Exception e) {
            rewritten = false;
        }
        ok("the database refuses to edit an announcement", !rewritten);
        boolean deleted = true;
        try {
            jdbc.update("DELETE FROM announcement WHERE group_id = ?::uuid", g2);
        } catch (Exception e) {
            deleted = false;
        }
        ok("the database refuses to delete an announcement", !deleted);

        // ---- the voucher answers for a fraudulent group
        step("Voucher penalty: recipient fraud in group 2 also penalizes the voucher");
        List<String> before = new ArrayList<>();
        r = call("GET", "/admin/disputes?status=open&size=100", adminToken, null);
        for (int i = 0; i < MiniJson.size(r.json(), "data"); i++) before.add(MiniJson.str(r.json(), "data." + i + ".id"));

        for (Mem payer : new Mem[] {g2m, g2t, g2s, plain}) {
            Mem recorder = (payer == g2t) ? g2m : g2t;
            r = call("POST", "/groups/" + g2 + "/cycles/1/contributions", recorder.token, j("memberId", payer.id));
            must(payer.name + " pays cycle 1", r, 200);
            String pid = r.s("payments.-1.id");
            must(payer.name + " confirms", call("POST", "/groups/" + g2 + "/cycles/1/payments/" + pid + "/confirm",
                    payer.token, null), 200);
        }
        String po = "/groups/" + g2 + "/cycles/1/payout";
        must("treasurer records the payout", call("POST", po, g2t.token, j("amount", 40000)), 200);
        must("the secretary says he did not receive it", call("POST", po + "/recipient-response", g2s.token,
                j("confirmed", false, "reason", "Rien recu.")), 200);
        ok("treasurer gives his statement", ok2xx(call("POST", po + "/dispute/statement", g2t.token,
                j("statement", "Tout a ete remis."))));

        String dId = null;
        r = call("GET", "/admin/disputes?status=open&size=100", adminToken, null);
        for (int i = 0; i < MiniJson.size(r.json(), "data"); i++) {
            String id = MiniJson.str(r.json(), "data." + i + ".id");
            if (!before.contains(id)) dId = id;
        }
        ok("the new dispute is in the admin list", dId != null);
        must("admin resolves it as recipient fraud", call("POST", "/admin/disputes/" + dId + "/resolve", adminToken,
                j("resolutionType", "recipient_fraud", "note", "Fraude du beneficiaire, test automatique.")), 200);

        ok("the recipient has a recipient_fraud penalty", 1 == jdbc.queryForObject(
                "SELECT count(*) FROM score_penalty WHERE member_id = ?::uuid AND kind = 'recipient_fraud'",
                Integer.class, g2s.id));
        ok("the voucher has a voucher_fraud penalty of 10%", 1 == jdbc.queryForObject(
                "SELECT count(*) FROM score_penalty WHERE member_id = ?::uuid AND kind = 'voucher_fraud' AND percent = 10",
                Integer.class, plain.id));
        ok("group 2 is suspended", "suspended".equals(
                jdbc.queryForObject("SELECT status FROM tontine_group WHERE id = ?::uuid", String.class, g2)));
    }

    /** A fresh Super Admin, created in the database and enrolled in 2FA (enrolment logs it in). */
    private String superAdminToken() {
        String email = "super-" + UUID.randomUUID().toString().substring(0, 8) + "@test.td";
        String pass = "Super#Flow2026";
        jdbc.update("INSERT INTO admin (id, full_name, email, password_hash, role) VALUES (gen_random_uuid(), ?, ?, ?, 'super_admin')",
                "Flow Super Admin", email, encoder.encode(pass));
        R r = call("POST", "/auth/admin/login", null, j("email", email, "password", pass));
        String challenge = r.s("challengeId");
        r = call("POST", "/auth/admin/2fa/setup", null, j("challengeId", challenge));
        String secret = r.s("secret");
        r = call("POST", "/auth/admin/2fa/setup/confirm", null,
                j("challengeId", challenge, "code", Totp.code(secret, Totp.stepAt(System.currentTimeMillis()))));
        must("super admin enrolled in 2FA", r, 200);
        String token = r.s("login.accessToken");
        ok("super admin received a token", token != null);
        return token;
    }

    // ---------------------------------------------------------------- lender (MFI)

    private void lenderFlow() {
        step("Lender: register, approval, lookup by code, consent, access log");
        String email = "mfi-" + UUID.randomUUID().toString().substring(0, 8) + "@test.td";
        String pass = "MfiFlowPass2026";
        R r = call("POST", "/auth/mfi/register", null, j("institutionName", "Flow MFI", "licenseNumber", "LIC-" + UUID.randomUUID().toString().substring(0, 6),
                "contactName", "Agent Test", "email", email, "phoneNumber", "+23566" + ThreadLocalRandom.current().nextInt(100000, 999999), "password", pass));
        ok("MFI registers (got " + r.status + ")", ok2xx(r));
        r = call("POST", "/auth/mfi/register", null, j("institutionName", "Flow MFI", "licenseNumber", "LIC-DUP",
                "contactName", "Agent Test", "email", email, "phoneNumber", "+23566123456", "password", pass));
        ok("registering the same email again gives the same kind of answer", ok2xx(r));

        r = call("POST", "/auth/mfi/login", null, j("email", email, "password", pass));
        ok("login before approval is refused (got " + r.status + ")", r.status == 403);
        mfiId = jdbc.queryForObject("SELECT id::text FROM mfi WHERE email = ?", String.class, email);
        must("admin approves the MFI", call("POST", "/admin/mfis/" + mfiId + "/approve", adminToken, j("note", "Test approval")), 200);
        r = call("POST", "/auth/mfi/login", null, j("email", email, "password", pass));
        must("login after approval", r, 200);
        mfiToken = r.s("accessToken");
        must("MFI profile", call("GET", "/mfi/me", mfiToken, null), 200);
        ok("a member token cannot use the MFI routes", call("GET", "/mfi/me", m[3].token, null).status == 403);

        Mem target = m[3];                                     // 3 qualifying cycles, consent OFF
        r = call("POST", "/mfi/score-lookups", mfiToken,
                j("phoneNumber", target.phone, "purpose", "personal_loan", "loanReference", "LOAN-001"));
        ok("lookup without consent asks for a code (got " + r.status + ")", ok2xx(r) && "code_sent".equals(r.s("status")));
        String lookupId = r.s("lookupId");
        String code = lastCode(target.phone);
        ok("the member received an SMS code", code != null);

        r = call("POST", "/mfi/score-lookups/" + lookupId + "/verify", mfiToken, j("code", "000000"));
        ok("a wrong code is refused", r.status != 200);
        r = call("POST", "/mfi/score-lookups/" + lookupId + "/verify", mfiToken, j("code", code));
        must("the right code shows the score", r, 200);
        Double sc = MiniJson.num(r.json(), "score.score");
        ok("lender sees a score between 300 and 850", sc != null && sc >= 300 && sc <= 850);
        r = call("POST", "/mfi/score-lookups/" + lookupId + "/verify", mfiToken, j("code", code));
        ok("the same code cannot be used twice", r.status != 200);

        r = call("POST", "/mfi/score-lookups", mfiToken,
                j("phoneNumber", randomPhone(), "purpose", "personal_loan", "loanReference", "LOAN-X"));
        ok("an unknown phone gets the same answer (no leak)", ok2xx(r) && "code_sent".equals(r.s("status")));

        must("member turns consent ON", call("PUT", "/members/me/lender-consent", target.token, j("enabled", true)), 200);
        r = call("POST", "/mfi/score-lookups", mfiToken,
                j("phoneNumber", target.phone, "purpose", "personal_loan", "loanReference", "LOAN-002"));
        ok("with consent the score is shown at once (got " + r.status + ")", ok2xx(r) && "ready".equals(r.s("status")));

        r = call("GET", "/members/me/lender-access-log", target.token, null);
        must("member reads the access log", r, 200);
        ok("the log shows both lookups", r.body.contains("LOAN-001") && r.body.contains("LOAN-002"));

        try {
            jdbc.update("UPDATE mfi_access_log SET purpose = 'hack'");
            ok("access log cannot be edited", false);
        } catch (DataAccessException e) {
            ok("access log cannot be edited (database refused)", true);
        }
        try {
            jdbc.update("DELETE FROM mfi_access_log");
            ok("access log cannot be deleted", false);
        } catch (DataAccessException e) {
            ok("access log cannot be deleted (database refused)", true);
        }
        must("member turns consent OFF again", call("PUT", "/members/me/lender-consent", target.token, j("enabled", false)), 200);
    }

    // ---------------------------------------------------------------- PDF report and QR

    private void reportFlow() {
        step("Report: PDF snapshot, live QR page, view counter, revoke");
        Mem x = m[3];
        R r = call("POST", "/members/me/score-reports", x.token, null);
        must("PDF report created", r, 200);
        ok("the answer is a PDF", r.body.startsWith("%PDF"));

        String url = null;
        for (var inv : Mockito.mockingDetails(pdfRenderer).getInvocations()) {
            if (inv.getMethod().getName().equals("render")) url = (String) inv.getArguments()[7];
        }
        ok("the secret link was captured from the PDF", url != null && url.contains("/r/"));
        reportToken = url.substring(url.lastIndexOf("/r/") + 3);

        r = call("GET", "/public/reports/" + reportToken, null, null);
        must("public JSON page opens without a login", r, 200);
        Double live = MiniJson.num(r.json(), "liveScore");
        Double printed = MiniJson.num(r.json(), "printedScore");
        System.out.println("   printed=" + printed + " live=" + live + " holder=" + r.s("holderName"));
        ok("the live score is a real score", live != null && live >= 300 && live <= 850);
        ok("printed score equals the live score right now", printed != null && printed.equals(live));

        r = call("GET", "/r/" + reportToken, null, null);
        ok("the QR page (HTML) opens", r.status == 200 && r.body.toLowerCase().contains("<html"));

        r = call("GET", "/members/me/score-reports", x.token, null);
        must("member lists his reports", r, 200);
        reportId = r.s("0.id");
        Double views = MiniJson.num(r.json(), "0.viewCount");
        ok("the view counter counted both visits (got " + views + ")", views != null && views >= 2);

        ok("an unknown link gives 404", call("GET", "/public/reports/" + "x".repeat(40), null, null).status == 404);
        must("member revokes the report", call("DELETE", "/members/me/score-reports/" + reportId, x.token, null), 200);
        ok("a revoked report gives 410", call("GET", "/public/reports/" + reportToken, null, null).status == 410);
    }

    // ---------------------------------------------------------------- anomaly flags

    private void anomalyFlow() {
        step("Anomaly flags: lowered thresholds, scan, review");
        anomalyParameters.setDisputeCount(1);              // our one dispute is enough for the test
        anomalyParameters.setBurstLookups(2);              // our lender made 3 lookups
        must("admin runs the scan", call("POST", "/admin/flags/scan", adminToken, null), 200);

        R r = call("GET", "/admin/flags?status=open&size=100", adminToken, null);
        must("admin lists open flags", r, 200);
        String disputeFlag = null, burstFlag = null;
        for (int i = 0; i < MiniJson.size(r.json(), "data"); i++) {
            String kind = MiniJson.str(r.json(), "data." + i + ".kind");
            String subject = MiniJson.str(r.json(), "data." + i + ".subjectId");
            if ("TREASURER_DISPUTES".equals(kind) && m[1].id.equals(subject)) disputeFlag = MiniJson.str(r.json(), "data." + i + ".id");
            if ("LOOKUP_BURST".equals(kind) && mfiId.equals(subject)) burstFlag = MiniJson.str(r.json(), "data." + i + ".id");
        }
        ok("the treasurer is flagged for disputes", disputeFlag != null);
        ok("the lender is flagged for a burst of lookups", burstFlag != null);

        must("scanning again raises nothing new for the same subject", call("POST", "/admin/flags/scan", adminToken, null), 200);
        r = call("GET", "/admin/flags?status=open&kind=TREASURER_DISPUTES&size=100", adminToken, null);
        int same = 0;
        for (int i = 0; i < MiniJson.size(r.json(), "data"); i++) {
            if (m[1].id.equals(MiniJson.str(r.json(), "data." + i + ".subjectId"))) same++;
        }
        ok("still exactly one open flag for the treasurer", same == 1);

        must("admin confirms the dispute flag", call("POST", "/admin/flags/" + disputeFlag + "/confirm", adminToken,
                j("note", "Confirme par le test")), 200);
        Boolean flagged = jdbc.queryForObject("SELECT is_flagged FROM member WHERE id = ?::uuid", Boolean.class, m[1].id);
        ok("the member row is marked flagged", Boolean.TRUE.equals(flagged));
        must("admin dismisses the lookup-burst flag", call("POST", "/admin/flags/" + burstFlag + "/dismiss", adminToken,
                j("note", "Test de charge, rien d'anormal")), 200);
    }

    // ---------------------------------------------------------------- suspend lender

    private void suspendLender() {
        step("Suspend the lender");
        must("admin suspends the MFI", call("POST", "/admin/mfis/" + mfiId + "/suspend", adminToken, j("note", "Test suspension")), 200);
        R r = call("POST", "/mfi/score-lookups", mfiToken,
                j("phoneNumber", m[3].phone, "purpose", "personal_loan", "loanReference", "LOAN-AFTER"));
        ok("a suspended lender is refused with the token it already had (got " + r.status + ")", r.status / 100 != 2);
        r = call("POST", "/auth/mfi/login", null, j("email", jdbc.queryForObject("SELECT email FROM mfi WHERE id = ?::uuid", String.class, mfiId), "password", "MfiFlowPass2026"));
        ok("a suspended lender cannot log in again (got " + r.status + ")", r.status != 200);
    }

    // ================================================================= helpers

    record R(int status, String body) {
        Object json() { return MiniJson.parse(body); }
        String s(String path) { return MiniJson.str(json(), path); }
    }

    private R call(String method, String path, String token, String body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(
                    "http://localhost:" + env.getProperty("local.server.port")
                            + (path.startsWith("/r/") ? "" : "/api/v1") + path))
                    .timeout(Duration.ofSeconds(20));
            if (token != null) b.header("Authorization", "Bearer " + token);
            if (body != null) b.header("Content-Type", "application/json");
            b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            HttpResponse<String> resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            return new R(resp.statusCode(), resp.body());
        } catch (Exception e) {
            throw new IllegalStateException(method + " " + path + " failed to run: " + e, e);
        }
    }

    private void step(String title) { System.out.println("\n--- " + title); }

    private void ok(String what, boolean cond) {
        if (!cond) {
            System.out.println("   FAIL  " + what);
            fail("FAILED: " + what);
        }
        checks++;
        System.out.println("   ok    " + what);
    }

    private void must(String what, R r, int expected) {
        boolean good = r.status == expected || (expected == 200 && r.status == 201);
        if (!good) {
            System.out.println("   FAIL  " + what + "  -> expected " + expected + ", got " + r.status);
            System.out.println("         body: " + r.body);
            fail("FAILED: " + what + " (HTTP " + r.status + ")");
        }
        checks++;
        System.out.println("   ok    " + what);
    }

    private boolean ok2xx(R r) {
        if (r.status / 100 != 2) System.out.println("         HTTP " + r.status + " body: " + r.body);
        return r.status / 100 == 2;
    }

    private static String lastCode(String phone) {
        for (int i = SMS.size() - 1; i >= 0; i--) {
            if (SMS.get(i)[0].equals(phone)) {
                Matcher mt = Pattern.compile("\\b(\\d{6})\\b").matcher(SMS.get(i)[1]);
                if (mt.find()) return mt.group(1);
            }
        }
        return null;
    }

    private static String randomPhone() {
        return "+235" + ThreadLocalRandom.current().nextLong(10_000_000L, 99_999_999L);
    }

    /** j("a", 1, "b", "x") gives {"a":1,"b":"x"}. */
    private static String j(Object... kv) {
        StringBuilder b = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) b.append(',');
            b.append('"').append(kv[i]).append("\":").append(val(kv[i + 1]));
        }
        return b.append('}').toString();
    }

    private static String val(Object o) {
        if (o == null) return "null";
        if (o instanceof Number || o instanceof Boolean) return o.toString();
        if (o instanceof List<?> l) {
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); b.append(val(l.get(i))); }
            return b.append(']').toString();
        }
        return "\"" + o.toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}