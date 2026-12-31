import java.nio.file.Files;
import java.nio.file.Path;
import com.example.hisaabkitaab.core.security.BackupCrypto;

// Uses the Android app's own production backup writer, with synthetic data only.
class AndroidFixture {
    public static void main(String[] args) throws Exception {
        String json = """
        {"schema":10,"createdAt":1796000000000,
        "accounts":[{"id":"x","name":"Bank","kind":"BANK","currency":"PKR","createdAt":1},
                    {"id":"broker","name":"Broker","kind":"BROKER","currency":"PKR","createdAt":1},
                    {"id":"y","name":"Salary","kind":"INCOME","currency":"PKR","createdAt":1},
                    {"id":"z","name":"Sam","kind":"RECEIVABLE","currency":"PKR","createdAt":1}],
        "categories":[{"id":"subscription","name":"Subscriptions","direction":"EXPENSE"},{"id":"income.salary","name":"Salary","direction":"INCOME"}],
        "entries":[
        {"id":"a","logicalEventId":"ea","type":"INCOME","title":"Work","notes":"","epochDay":20000,"createdAt":2,"version":1,"source":"manual","idempotencyKey":"a","occurredAt":null},
        {"id":"b","logicalEventId":"eb","type":"LEND","title":"Lent","notes":"","epochDay":20001,"createdAt":3,"version":1,"source":"manual","idempotencyKey":"b","occurredAt":null},
        {"id":"c","logicalEventId":"ec","type":"LOAN_REPAID_TO_USER","title":"Return","notes":"","epochDay":20002,"createdAt":4,"version":1,"source":"manual","idempotencyKey":"c","occurredAt":null}],
        "postings":[
        {"entryId":"a","accountId":"x","position":0,"signedMinor":5000000,"categoryId":null},
        {"entryId":"a","accountId":"y","position":1,"signedMinor":-5000000,"categoryId":"income.salary"},
        {"entryId":"b","accountId":"z","position":0,"signedMinor":300000,"categoryId":null},
        {"entryId":"b","accountId":"x","position":1,"signedMinor":-300000,"categoryId":null},
        {"entryId":"c","accountId":"x","position":0,"signedMinor":100000,"categoryId":null},
        {"entryId":"c","accountId":"z","position":1,"signedMinor":-100000,"categoryId":null}],
        "rules":[{"id":"r","merchant":"work","income":true,"categoryId":"income.salary","accountId":"x","createdAt":1}],
        "brokerValues":[{"id":"v","accountId":"broker","epochDay":20010,"valueMinor":80000,"cashMinor":20000,"includesCash":false,"createdAt":1}],
        "brokerPlans":[{"accountId":"broker","monthlyTargetMinor":40000}],
        "reconciliations":[{"accountId":"x","epochDay":20004,"balanceMinor":4800000,"postingCount":3,"createdAt":1}],
        "closes":[{"startDay":20000,"endDay":20031,"version":1,"closedAt":1796000000000,"income":5000000,"spending":0,"inflow":5100000,"outflow":300000,"entryCount":3,"liquidAtEnd":4800000}],
        "recurring":[{"id":"bill","title":"Family subscription","income":false,"categoryId":"subscription","amountMinor":60000,"cadence":"MONTHLY","anchorDay":20002,"activeFrom":20002},
                     {"id":"income","title":"Salary","income":true,"categoryId":"income.salary","amountMinor":5000000,"cadence":"MONTHLY","anchorDay":20000,"activeFrom":20000}],
        "recurringSplitShares":[{"recurringId":"bill","receivableId":"z","minor":30000,"position":0}],
        "debtPayments":[{"debtEventId":"eb","paymentEventId":"ec"}],"budgets":[]}
        """;
        byte[] bytes = BackupCrypto.INSTANCE.encrypt(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), "synthetic-demo-only".toCharArray());
        Files.write(Path.of(args[0]),bytes);
    }
}
