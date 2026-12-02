"""Check whether a named course can be discovered on a deployed API, without credentials."""
import argparse
import json
import sys
from urllib.parse import quote, urlencode, urlsplit
from urllib.request import ProxyHandler, build_opener


def verify(origin, title):
    base = origin.rstrip("/")
    url = urlsplit(base)
    if (not url.hostname or url.username or url.password or url.path or url.query or url.fragment
            or not (url.scheme == "https" or url.scheme == "http" and url.hostname in ("127.0.0.1", "localhost"))):
        raise ValueError("Use an HTTPS origin or the loopback URL of a deployed server")
    client = build_opener(ProxyHandler({}))

    def data(path):
        with client.open(base + "/api/v1/" + path, timeout=10) as res:
            body = json.load(res)
        if body.get("code") != "OK":
            raise ValueError("API did not report success")
        return body["data"]

    def matching(path, filters, project):
        page = 1
        while True:
            params = urlencode({**filters, "page": page, "pageSize": 50})
            listing = data(path + "?" + params)
            for row in listing["items"]:
                item = project(row)
                if item["title"] == title:
                    yield item["id"]
            if not listing["items"] or page * 50 >= listing["total"]:
                return
            page += 1

    ids = set(matching("search", {"q": title, "kind": "course"}, lambda row: row["item"]))
    if not ids:
        raise ValueError("No published course with this exact title in search")
    if len(ids) != 1:
        raise ValueError("Multiple published courses have this exact title")
    course_id = ids.pop()
    if course_id not in matching("courses", {}, lambda row: row):
        raise ValueError("Course missing from public catalog")
    path = "courses/" + quote(course_id, safe="")
    course = data(path)
    lessons = data(path + "/lessons?page=1&pageSize=1")
    if course["id"] != course_id or course["title"] != title or not lessons["items"]:
        raise ValueError("Public course detail or first lesson is missing")
    lesson = lessons["items"][0]
    if lesson["courseId"] != course_id or not lesson.get("durationSeconds"):
        raise ValueError("Invalid first lesson")
    return {"title": title, "courseId": course_id, "firstLessonId": lesson["id"],
            "lessonCount": lessons["total"], "firstLessonSeconds": lesson["durationSeconds"],
            "accessPolicy": course["accessPolicy"]}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("origin", help="For example, https://api.chengxinjian.com")
    parser.add_argument("title", help="Exact published course title")
    args = parser.parse_args()
    try:
        print(json.dumps(verify(args.origin, args.title), ensure_ascii=False))
    except (ValueError, OSError, KeyError, TypeError, IndexError) as err:
        sys.exit("Public course verification failed: " + str(err))
