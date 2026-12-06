"""Install the immutable trial texts in the dedicated client trial database."""
import hashlib
import subprocess
from pathlib import Path

VERSION = "trial-2026-12-06.1"
DOCS = Path(__file__).resolve().parents[2] / "docs/agreements/client-trial/2026-12-06"
MYSQL = [
    "docker", "exec", "-i", "cxj_client_trial-mysql-1", "sh", "-ec",
    'test "$MYSQL_DATABASE" = cxj_client_trial; export MYSQL_PWD="$MYSQL_PASSWORD"; '
    'exec mysql --user="$MYSQL_USER" --default-character-set=utf8mb4 --batch '
    '--skip-column-names "$MYSQL_DATABASE"',
]


def literal(text):
    return "CONVERT(0x" + text.encode().hex() + " USING utf8mb4)"


def main():
    sql = [
        "START TRANSACTION",
        "SELECT agreement_type FROM agreement_publication_lock "
        "WHERE agreement_type IN ('user','privacy') ORDER BY agreement_type FOR UPDATE",
        "CREATE TEMPORARY TABLE verify_agreement (ok INT NOT NULL CHECK(ok=1))",
    ]
    for kind, name in (("user", "用户协议"), ("privacy", "隐私政策")):
        content = (DOCS / (kind + ".md")).read_text(encoding="utf-8")
        title = literal("【仅供测试】甲方小范围体验" + name)
        key = f"agreement_type='{kind}' AND version='{VERSION}'"
        sql.append(
            "INSERT INTO agreement_version "
            "(agreement_type,version,title,content,effective_at,published,test_only) "
            f"SELECT '{kind}','{VERSION}',{title},{literal(content)},UTC_TIMESTAMP(6),TRUE,TRUE "
            f"WHERE NOT EXISTS (SELECT 1 FROM agreement_version WHERE {key})"
        )
        digest = hashlib.sha256(content.encode()).hexdigest()
        sql.append(
            "INSERT INTO verify_agreement SELECT COUNT(*) FROM agreement_version "
            f"WHERE {key} AND BINARY title=BINARY {title} AND SHA2(content,256)='{digest}' "
            "AND published=TRUE AND test_only=TRUE AND effective_at<=UTC_TIMESTAMP(6)"
        )
    sql.append("COMMIT")
    subprocess.run(MYSQL, input=";\n".join(sql) + ";\n", text=True, check=True)


if __name__ == "__main__":
    main()
