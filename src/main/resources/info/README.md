# 정보 탭 글 고치기

프로그램의 **정보** 탭에 나오는 글은 모두 이 폴더에 있습니다. Java 코드를 고치지 않고 이 파일들만 고치면 됩니다.

| 파일 | 화면 |
|---|---|
| `sections.txt` | 왼쪽 메뉴 이름·순서, 메뉴마다 보여 줄 파일 |
| `sources.html` | 데이터 출처 |
| `tech.html` | 기술 스택 |
| `apis.html` | API · 라이브러리 |

ERD 그림은 글이 아니라 실행 중인 DB 구조를 읽어 그립니다 (`sections.txt`의 `@erd`).

## 쓰는 법

- 파일은 UTF-8로 저장합니다.
- Swing이 보여 주는 HTML은 오래된 HTML 3.2 수준입니다. 아래 태그는 잘 됩니다.
  - 제목 `<h2>` `<h3>`, 문단 `<p>`, 줄바꿈 `<br>`, 굵게 `<b>`, 기울임 `<i>`, 코드 `<code>`
  - 목록 `<ul><li>…</li></ul>`, 표 `<table border="1" cellpadding="6" cellspacing="0"><tr><td>…</td></tr></table>`
- CSS(`style=`)는 일부만 됩니다. 링크(`<a>`)는 눌러도 열리지 않으니 주소는 글자로 적습니다.
- `<`, `>`, `&`를 글자로 쓰려면 `&lt;`, `&gt;`, `&amp;`로 적습니다.

## 반영

고친 뒤 JDK 25로 다시 빌드하면 반영됩니다.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@25   # macOS(Homebrew) 예
mvn clean package
```
