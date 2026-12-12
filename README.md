# SWYP-INVITE-BE

Java 21, Spring Boot 4, MySQL 8.4, Swagger(springdoc)

## 실행 방법

사전 준비: JDK 21, Docker

처음 한 번, 개인정보 암호화 키를 넣은 `.env`를 만든다. 없으면 서버가 뜨지 않는다.

```bash
[ -f .env ] || echo "PII_ENCRYPTION_KEY=$(openssl rand -base64 32)" > .env
```

- `.env`는 git에 올라가지 않는다. 필요한 변수 이름은 `.env.example`에 있다.
- 값은 `이름=값` 형식으로 적고 따옴표와 공백을 넣지 않는다.

```bash
./gradlew bootRun
```

- MySQL 컨테이너는 `compose.yaml`로 자동 기동되고 접속 정보도 자동으로 주입된다.
- Swagger UI: http://localhost:8080/swagger-ui/index.html (프로필을 지정하지 않은 로컬 실행에서만 열린다. `SPRING_PROFILES_ACTIVE=prod`에서는 꺼진다)

### Docker로 서버까지 띄우기

JDK 없이 Docker만으로 서버와 MySQL을 함께 띄운다. 로컬 실행용이며 배포 방식은 아직 정하지 않았다.

```bash
docker compose --profile app up --build
```

- 끝낼 때는 `Ctrl+C` 또는 `docker compose --profile app stop`. `down`은 MySQL 컨테이너까지 지워 로컬 DB 데이터가 사라진다.
- `./gradlew bootRun`과 같은 8080 포트를 쓰므로 둘을 동시에 띄울 수 없다.

### 로컬 DB 초기화

테이블은 서버가 뜰 때 Flyway가 `src/main/resources/db/migration`의 SQL로 만든다. 출시 전에는 `V1__init.sql`을 고칠 수 있는데, 이미 적용한 로컬 DB에서는 내용이 바뀐 것을 알아채고 서버가 뜨지 않는다. 그때는 로컬 DB를 지우고 다시 띄운다. 로컬 데이터는 사라진다.

```bash
docker compose --profile app down
```

## 빌드와 테스트

```bash
./gradlew build
```

테스트는 Testcontainers로 MySQL을 띄우므로 Docker가 실행 중이어야 한다.

코드 모양이 포매터와 다르면 빌드가 실패한다. `./gradlew spotlessApply`로 맞춘다.

## 카카오 로그인

로그인은 브라우저를 `GET /api/v1/auth/login/kakao`로 보내면 시작된다. 끝나면 서버가 프론트엔드의 `/login/callback`으로, 실패하면 `/login?error=KAKAO_AUTH_FAILED`로 보낸다.

카카오 키가 없어도 서버는 뜬다. 카카오 로그인만 실패한다.

실제로 로그인해 보려면 카카오 개발자 사이트에서 앱을 만들고 `.env`에 값을 넣는다.

```
KAKAO_CLIENT_ID=앱의 REST API 키
KAKAO_CLIENT_SECRET=앱의 Client Secret
FRONTEND_URL=http://localhost:8080
```

카카오 앱 설정

- 카카오 로그인을 켠다.
- 동의 항목에서 닉네임을 필수 동의로 둔다.
- Client Secret을 켠다.
- 돌아올 주소(Redirect URI)에 `{SERVER_URL}/api/v1/auth/callback/kakao`를 등록한다. `SERVER_URL`을 비워 두면 `FRONTEND_URL`을 쓴다. 주소마다 따로 등록한다.

프론트엔드 없이 볼 때는 `FRONTEND_URL`을 서버 주소(`http://localhost:8080`)로 두고 브라우저에서 `http://localhost:8080/api/v1/auth/login/kakao`를 연다. 로그인이 끝나면 `/login/callback`으로 이동하고 404 응답이 보인다(그 화면은 프론트엔드의 것이다). 세션 쿠키는 내려와 있다. 실패하면 `/login?error=KAKAO_AUTH_FAILED`로 이동하고 401 응답이 보인다.

프론트엔드와 함께 볼 때는 `FRONTEND_URL`을 프론트엔드 주소로 둔다. 비워 두면 `http://localhost:3000`이다.

로그인이 실패하면 서버 로그에 `카카오 로그인 실패`와 이유가 남는다.

## 프론트엔드와 다른 주소로 띄울 때

프론트엔드(`https://moimzip.kr`)가 백엔드(`https://dev-api.moimzip.kr`)를 직접 부를 때는 `.env`에 아래 값을 넣는다.

```
FRONTEND_URL=https://moimzip.kr
SERVER_URL=https://dev-api.moimzip.kr
COOKIE_DOMAIN=moimzip.kr
```

- CORS는 `FRONTEND_URL` 한 곳에서 오는 요청만 쿠키와 함께 허용한다.
- `COOKIE_DOMAIN`은 CSRF 토큰 쿠키(`XSRF-TOKEN`)의 도메인이다. 이 값이 없으면 프론트엔드가 토큰 쿠키를 읽지 못한다.
- 카카오 앱의 돌아올 주소에 `https://dev-api.moimzip.kr/api/v1/auth/callback/kakao`를 등록한다.

## 배포 환경 변수

```
SPRING_PROFILES_ACTIVE=prod
SPRING_DATASOURCE_URL=jdbc:mysql://<host>:3306/<db>
SPRING_DATASOURCE_USERNAME=
SPRING_DATASOURCE_PASSWORD=
PII_ENCRYPTION_KEY=
KAKAO_CLIENT_ID=
KAKAO_CLIENT_SECRET=
FRONTEND_URL=
```

`PII_ENCRYPTION_KEY`는 32바이트를 Base64로 적은 값이다. 없으면 서버가 뜨지 않는다. 로컬에서 쓰던 값을 운영에 쓰지 않는다.

`FRONTEND_URL`은 사용자가 브라우저에서 보는 프론트엔드 주소다(끝에 `/`를 붙이지 않는다). 카카오가 돌아올 주소와 로그인 뒤 이동할 화면의 주소를 이 값으로 만든다.

## SES 리마인드 이메일 전송

호스트가 입력한 제목·본문을 일반 텍스트로 수신자 한 명에게 전송한다. 초대장 링크나 기본 안내 문구를 추가하지 않는다. 내부 `ReminderEmailSender.send(recipient, title, message)`를 사용하며 공개 발송 API는 두지 않는다.

기본은 비활성화다. SES 설정 없이도 기존 기능을 실행할 수 있다. 활성화하려면 `.env`에 아래 값을 넣는다. 발신 주소는 설명용 예시다.

```text
SES_ENABLED=true
SES_REGION=ap-northeast-2
SES_FROM_EMAIL=no-reply@example.com
```

- 사용할 리전의 SES에서 인증한 발신 주소 또는 도메인을 사용한다. `SES_REGION`을 생략하면 `AWS_REGION`, 둘 다 없으면 `ap-northeast-2`를 사용한다.
- 활성화 시 발신 주소·리전이 없거나 발신 주소 형식이 잘못되면 시작에 실패한다.
- AWS SDK 기본 자격 증명 체인을 사용한다. 운영에서는 `ses:SendEmail` 권한이 있는 EC2 IAM 역할을 사용하고, 키를 코드에 넣지 않는다.
- SES 샌드박스에서는 인증된 수신 주소 또는 SES 메일박스 시뮬레이터만 사용 가능하다. 일반 참석자에게 보내려면 해당 리전의 운영 액세스 승인이 필요하다.
- 성공 시 반환하는 `messageId`는 SES 접수 결과다. 수신함 도착을 보장하지 않는다.
- SDK 자동 재시도는 끄고, 전체 호출은 10초·단일 시도는 5초로 제한한다. 오류는 호출자에게 전달한다. 타임아웃은 SES 접수 여부가 불명확할 수 있어 후속 재시도 시 중복 발송 가능성을 고려해야 한다.
- 수신자·제목·본문 및 개인정보가 포함될 수 있는 AWS 오류 원문을 로그에 남기지 않는다.

자동 테스트는 SDK 모킹과 로컬 HTTP 서버를 사용하며 실제 AWS 메일을 보내지 않는다. 실제 SES 인증·IAM 권한·샌드박스 상태·수신함 도착은 별도 연동 검증이 필요하다.

## 리마인드 예약 작업

`REMINDER_DISPATCH_ENABLED=true`로 켜면 서버 시작 1분 후부터 실행하고, 이전 실행 종료 1분 뒤 다음 작업을 시작한다. 기본값은 `false`이며 활성화에는 `SES_ENABLED=true`와 위 SES 설정이 필요하다. 전송기가 없으면 시작에 실패한다. 운영 환경에서 설정을 켜면 실제 예약 메일을 발송한다.

- 한 실행에서 예약·중단 시도·발송 대기 후보를 각각 최대 100개 처리한다. 예약 시각은 발송 가능 시점이며 polling과 순차 전송으로 지연될 수 있다.
- 예약 시각까지 등록된 `ATTENDING` 응답 중 이메일이 있는 응답을 한 번 확정한다. 기준은 기존 `created_at`의 초 단위 DB 기록이므로 같은 초 안의 등록 순서는 구분하지 않는다. 동일 이메일의 별도 응답은 별도 대상이다. 대상 0명도 `NO_TARGETS`로 종료하며 나중에 등록된 응답은 추가하지 않는다.
- 이벤트 행을 잠그는 짧은 트랜잭션에서 발송을 선점하고, 트랜잭션 밖에서 SES를 호출한 후 결과를 저장한다. 대상 확정 후 API-14 수정은 `409 REMINDER_DISPATCH_STARTED`로 차단한다.
- 첫 실패로부터 최소 1분 뒤 최대 1회 재시도한다. 행사 시작 시각부터는 최초·재시도 요청 모두 하지 않는다. 호출 중이던 메일의 실제 도착 시각은 제어하지 않는다.
- 결과 저장 없이 중단된 `SENDING`은 선점 2분 후 회수하고 같은 횟수 제한을 적용한다. 늦게 도착한 이전 시도의 결과는 현재 시도 번호와 상태를 검사해 무시한다.
- `reminder_deliveries`에 개별 `SENT` / `FAILED`를 보존한다. 전체 예약의 `SENT`는 모든 대상의 처리 종료를 의미하며 전체 성공을 보장하지 않는다. 미시작은 `dispatch_started_at=NULL`, 시작 후에는 대상 수와 종료 사유를 함께 보관한다.
- SES 접수와 DB 저장은 원자적으로 처리할 수 없다. 접수 직후 서버가 중단되거나 응답이 유실되면 재시도에서 중복 메일이 생길 수 있다. 정상 처리된 `SENT`는 다시 요청하지 않지만 정확히 한 번 발송을 보장하지 않는다.

행사 일시 변경 API는 같은 이벤트 잠금과 `dispatch_started_at`을 확인해야 한다. 아직 시작하지 않은 예약 취소와 이미 처리한 예약 보존은 해당 API 담당 범위다. 데이터 만료·파기 작업은 이 예약 작업에 포함하지 않는다. V1 스키마가 바뀌었으므로 기존 DB에는 팀의 초기화·마이그레이션 절차가 필요하다. 자동으로 DB를 초기화하지 않는다.

## 만료된 이메일·이벤트 정산 정보 정리

`EVENT_EXPIRY_CLEANUP_ENABLED=true`로 켜면 행사 시작 시각 +48시간부터 게스트 이메일(`rsvps.email`)과 이벤트 정산 정보(`events.settlement_info`)를 NULL로 정리한다. 최신 `backend.md` v0.36 기준으로 이름·참석 여부·응답 기록은 유지하며, 기존 참석 인원 집계도 유지한다. 회원 프로필의 이메일·정산 정보와 이벤트 사진은 변경하지 않는다.

기본은 `false`다. 켜면 기존 만료 데이터도 실제로 정리하므로 적용 환경을 확인해야 한다. 서버 시작 1분 후부터 이전 실행 종료 1분 간격으로, 만료되었고 정리할 값이 남은 이벤트를 한 번에 최대 100개 처리한다. 정확히 48시간이 되는 순간과 실제 정리 사이에는 실행 간격·처리 시간에 따른 지연이 있으며, 기존 조회 API의 만료 차단·숨김은 이 작업의 실행 여부와 별개로 적용된다.

이벤트별 트랜잭션에서 이벤트 행을 잠그고 현재 만료 여부를 다시 확인한 뒤 두 정보를 함께 정리한다. 실패하면 해당 이벤트 변경을 롤백하고 다음 이벤트를 처리하며, 남은 값은 다음 실행에서 다시 시도한다. 완료 표시 컬럼을 추가하지 않고 실제 남아 있는 값으로 대상을 찾아 반복 실행과 재시작에 대응한다. 새로운 테이블·컬럼·스키마 초기화는 필요하지 않다. 1년 뒤 이벤트·사진 삭제와 미사용 업로드 사진 정리는 별도 작업이다.

## 1년 보관 기간 만료 이벤트·사진 삭제

`EVENT_RETENTION_DELETE_ENABLED=true`로 켜면 행사 시작 시각 +달력 1년부터 회원·라이트 이벤트를 정리한다. 윤일 행사도 기존 `EventTimePolicy`와 같은 `plusYears(1)` 경계를 사용한다. 기본값은 `false`이며 활성화에는 `S3_BUCKET`, `AWS_REGION` 설정이 필요하다. 서버 시작 1분 후부터 이전 실행 종료 1분 간격으로 후보 이벤트를 최대 100개 처리한다. ID 순서로 다음 후보부터 이어서 조회하고 끝에 도달하면 처음부터 재검사한다. 커서는 프로세스 메모리에만 있어 서버 재시작 시 처음부터 다시 검사하며, 실패한 앞쪽 이벤트가 뒤쪽 처리를 계속 막지 않도록 한다.

현재 리마인드 발송·48시간 정리·1년 삭제 작업이 동시에 실행될 수 있도록 스케줄러 스레드를 3개로 설정한다. S3 호출이 오래 걸려도 다른 두 작업의 실행 여유를 남긴다. 작업을 더 추가하거나 스케줄러 구성을 바꾸면 실행 용량을 다시 검토해야 한다.

사진이 있으면 S3 삭제가 성공한 뒤 이벤트를 삭제한다. 사진이 없으면 DB만 삭제한다. 참석 응답·체크리스트·리마인드·개별 발송 기록은 기존 DB 외래 키의 연쇄 삭제로 함께 지운다. S3 실패 시 DB를 유지하며 다음 실행에서 재시도한다. 사진 삭제 후 DB 저장 실패도 남은 이벤트를 기준으로 재처리한다. 별도 작업 테이블은 추가하지 않으며, S3 장애가 지속되면 개인정보를 포함한 DB의 물리 삭제도 지연될 수 있다. 조회 API의 보관 종료 차단은 기존대로 적용된다.

준비와 최종 DB 삭제는 이벤트 행을 잠그는 짧은 트랜잭션에서 수행하고 S3 호출은 트랜잭션 밖에서 수행한다. 최종 삭제 전에 행사 일시·사진 URL·현재 보관 기한을 재확인한다. 다른 이벤트가 같은 사진 URL을 사용하면 자동 삭제를 보류하므로 해당 데이터는 운영 확인이 필요하다. S3 호출 중 새로운 사진 참조가 생기는 경쟁을 현재 스키마만으로 완전히 막지는 못한다. 사진 연결 API는 객체 키의 단독 소유를 보장해야 하며, 서로 다른 URL이 같은 객체를 가리키는 별칭도 본 작업에서 관리하지 않는다.

삭제 주소는 HTTPS인 설정 버킷의 AWS S3 virtual-host/path-style 주소와 `invitations/<UUID>.jpg|png|webp` 경로만 허용한다. 다른 버킷·호스트·임의 키·쿼리·인코딩 경로는 거부하고 DB를 유지한다. 사용자 URL에 직접 HTTP 요청하지 않는다. SDK의 기본 자격 증명 체인을 사용하고 각 S3 API는 전체 10초·단일 시도 5초, SDK 자동 재시도 없이 다음 작업에서 재처리한다.

S3 버전 관리가 미설정이면 일반 객체 삭제를 수행한다. `Enabled`/`Suspended`이면 정확히 같은 객체 키의 모든 버전과 삭제 마커를 조회·삭제한 뒤 남은 버전이 없는지 확인한다. 비슷한 prefix의 다른 객체는 지우지 않는다. IAM에는 `s3:GetBucketVersioning`, `s3:DeleteObject`가 필요하며 버전 관리 버킷은 `s3:ListBucketVersions`, `s3:DeleteObjectVersion`도 필요하다. Object Lock·MFA·권한 거절은 실패로 남기고 우회하지 않는다. [S3 DeleteObject](https://docs.aws.amazon.com/AmazonS3/latest/API/API_DeleteObject.html), [ListObjectVersions](https://docs.aws.amazon.com/AmazonS3/latest/API/API_ListObjectVersions.html)

실제 버킷 설정·권한·삭제 결과는 별도 AWS 연동 검증 대상이다. 자동 테스트에서는 SDK를 대체하며 실제 S3 파일을 삭제하지 않는다. 새 스키마나 DB 초기화는 필요하지 않으며 미사용 업로드 사진 정리와 회원 탈퇴 시 사진 삭제는 별도 작업이다.

## 문서

- [Git 컨벤션](docs/git-convention.md)
- [코드 구조](docs/architecture.md)
