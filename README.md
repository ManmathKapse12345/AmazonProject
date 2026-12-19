# Ek Sweater (एक स्वेटर)

**To warm a six-year-old, buy a sweater for a sixteen-year-old.**

A school can afford a few new sweaters. Ek Sweater tells the teacher which sizes to buy and who passes their old one to whom, so one new sweater can warm a whole line of children, down to one who had none.

Giving the six-year-old a new sweater is safer for that child. The line also gets a better fit to the children in between.

**Watch the demo (2:43): https://youtu.be/3PG5VPESoEI**

**Try it: https://main.d3fsf0cx2pbisr.amplifyapp.com** (no login). Tap "Add one sweater", then "Use my class list" and "Fill with a made-up school".

| One new sweater, five children | What to buy | Line day |
|---|---|---|
| <img src="images/first-screen.jpg" width="240" alt="Five children of different heights, each in a sweater that fits, after one size 40 was bought"> | <img src="images/buy-list.jpg" width="240" alt="Buy list: one size 40, two size 38 and two size 36, with the line each new sweater starts"> | <img src="images/line-day.jpg" width="240" alt="Line day screen: Roll 17 gets the 40, with buttons for done, old one torn or kept, and skip, in English and Hindi"> |

Built for Winter Hacks (WeMakeDevs x AWS), 17 to 20 December 2026.

## The problem

Uniform money can arrive after winter does. On 1 December 2026 it had not reached the families of 36,395 of the 2,99,242 pupils in Budaun's council schools, [Amar Ujala reported](https://www.amarujala.com/uttar-pradesh/budaun/winter-sets-in-over-36000-schoolchildren-lack-sweaters-badaun-news-c-123-1-sbly1001-178844-2026-12-01). That counts money not paid, not children without sweaters. In a [Sona News TV report](https://www.youtube.com/watch?v=4eTWlyhhlCI) from Jharkhand on 12 December 2026, Class 6 students said they could not buy sweaters because the money had not come.

Some teachers already step in. In Mandi, Himachal Pradesh, a contract teacher used their own salary to buy warm shoes and socks for all 14 students, [NewzRadar reported](https://thenewzradar.com/himachal-pradesh/mandi/himachal-govt-contractual-school-teacher-uses-modest-salary-to-shield-students-from-winter-chill/) in January 2025.

We found no count of children who come in outgrown sweaters, and we have not spoken to a teacher yet. Those are the biggest open questions here.

A teacher who can buy five sweaters has a hard question: which sizes, and who gets what? Giving each one to a child with none helps five children. But in a school where everyone wears the same sweater, an older child's outgrown one fits someone younger:

```
NEW 40 -> Roll 52 -> 36 -> Roll 14 -> 32 -> Roll 31 -> 28 -> Roll 22 -> 24 -> Roll 8 (had none)
```

The best sizes depend on every child at once, and one absent child or torn sweater changes the answer for everyone after them.

## How it works

1. **Class list.** For each roll number, the teacher taps the size on the sweater and how it fits. No names, no photos.
2. **Buy list.** The teacher enters how many sweaters they can buy. The app picks the sizes and shows who passes to whom.
3. **Line day.** One instruction at a time, in English and Hindi. If a child is absent, or an old sweater is torn or kept, one tap works out the rest of the line again. "Share with a second phone" lets a helper open the same line.
4. **Slips.** A printable slip for each child. It says they *may* get a sweater, because the line can change on the day.

**Privacy.** Line day and the slips use the same words for every child, so they never say who had none. Children watching can still see who hands nothing over, so call them one at a time. The list is deleted after 30 days, or at once with "Delete this list".

## Does it help?

We simulated 1,000 **made-up** schools of 300 children, using the app's own planner. This is not real school data. With 5 new sweaters, the table shows children who end up with one that fits, and in brackets how many of those had no usable sweater:

| On the day | New sweaters straight to children with none | Careful planning by hand | **Ek Sweater** |
|---|---|---|---|
| Nothing goes wrong | 5 (5) | 35.2 (5) | **40.8 (5)** |
| 25% absent | 5 (5) | 28.0 (4.4) | **36.1 (4.8)** |
| 25% absent, 10% torn | 5 (5) | 20.6 (2.7) | **26.8 (2.5)** |
| 25% absent, 20% torn | 5 (5) | 15.2 (1.7) | **19.8 (1.2)** |

Careful planning by hand means: buy the biggest sizes, pass each old sweater to a child whose own is wanted next, and end each line with a child who has none. If someone is absent, call the next child of that size.

**Where it wins.** It fits about 5 to 8 more children in a school of 300. With a quarter of them absent, careful hand planning fits 28 and Ek Sweater fits 36.

**Where it loses.**
- It reaches about as many children with none as careful hand planning, and fewer when many sweaters are torn. If they are the only goal, hand them the new sweaters directly. That reaches 5 of them, against 2.5 for Ek Sweater when 1 in 10 old sweaters turns out torn. Those children stand at the end of each line, and a family that keeps its old sweater breaks the line just as a torn one does. So the app asks the teacher to check for tears while making the list.
- It does not fit the most children in every class. In the app's 60-child sample, careful hand planning fits 24 and Ek Sweater fits 22, but the hand plan reaches 4 children with none and Ek Sweater reaches 5. The app shows this comparison to the teacher.

Every input is our assumption, listed at the top of [Simulation.java](scripts/Simulation.java). Only the absence rate is close to a published figure: 75.9% of children were present in rural government primary schools in [ASER 2024](https://pib.gov.in/FactsheetDetails.aspx?Id=149118).

## How it is built

```
Page            -->  API Gateway    -->  Lambda          -->  DynamoDB
HTML, CSS, JS        20 requests         Java 21,             one item
on AWS Amplify       a second            SnapStart            per line
                                            |
                                         ChainPlanner and Line
                                         (plain Java, no AWS code)
```

**The planner.** Each size is a point. Each child is a one-way road from the size they need to the size they hand over, so one sweater's journey is a path. [ChainPlanner](src/main/java/eksweater/core/ChainPlanner.java) finds the best set of paths as a maximum-reward flow, using Bellman-Ford. Children with none come first, then the total fitted, then buying fewer sweaters.

**Repairs.** After every tap, [Line](src/main/java/eksweater/core/Line.java) plans again using only the sweaters in the teacher's hands, and prefers children who were already in the plan.

**Two phones at once.** Each line is one DynamoDB item with a version number, and the version check and the write are a single step. If two people tap at the same moment, one succeeds and the other gets the latest line.

| Choice | Why |
|---|---|
| Flow, not "biggest first" | It fits about 5 to 8 more children in our simulation |
| One item per line | One write per tap, with no multi-row transaction |
| No page framework | Three screens do not need one |

## Run it

You need Java 21, Maven and Node.js (we used 24). Run these in Bash:

```bash
mvn test                                  # planner, line rules and API
node --test "src/test/web/*.test.mjs"     # page
mvn -q compile && java -cp target/classes scripts/Simulation.java
```

Eight database tests are skipped unless DynamoDB Local is running:

```bash
docker run -d --rm -p 127.0.0.1:8000:8000 amazon/dynamodb-local
```

To open the page on your computer, run this and go to http://localhost:8080. It uses our live API.

```bash
python -m http.server 8080 --directory web
```

<details>
<summary>Deploy your own copy to AWS</summary>

This needs the AWS CLI, the SAM CLI and an AWS profile. We have done it only in our own account, in Sydney.

1. `sam build`, then `sam deploy --stack-name ek-sweater --resolve-s3 --capabilities CAPABILITY_IAM`. It prints `ApiUrl`.
2. Put that address in `web/api.js` and `customHttp.yml`.
3. `bash scripts/deploy-page.sh` publishes the page and prints its address. The script uses a profile named `eksweater` and the Sydney region, so change those if yours differ.
4. Deploy the API again with `--parameter-overrides "PageOrigins=<page address>"`, so it accepts calls from your page.

</details>

## Tests

There are 67 Java tests and 17 page tests. On 18 December 2026, all 17 page tests and 59 Java tests passed on a fresh copy of this repository. The other 8 need DynamoDB Local. They last passed on 17 December. The only Java change since then is that an empty or very long link now gets "not found" instead of an error.

They include 20 threads saving the same line at once, where exactly one must succeed.

## Limits

- **Not used in a real school yet.** We have not spoken to a teacher, so we do not know whether families would accept a sweater passed on by a classmate.
- It works only where everyone wears the same sweater, in even sizes from 20 to 44. One list holds up to 500 children and 50 new sweaters.
- It offers each child their exact size, never one that is slightly too big.
- Every tap on line day needs internet.
- Anyone with a line's link can open and change it. The link is random and hard to guess, but do not post it.
- The class list and buy list show the teacher who has none, so keep those screens private.
- A mistaken tap on line day cannot be undone, and a size cannot be corrected there.
- The Hindi has not been checked by a Hindi speaker yet.

## AI tools and credits

We used Claude Code (Anthropic) to plan, write and test this project, including the Hindi, this README, and the screen recordings and captions in the demo video. The voice in the video is an AI voice, made with vidIQ. The app itself uses no AI.

Font: [Anek Devanagari](https://fonts.google.com/specimen/Anek+Devanagari), from Google Fonts (SIL Open Font License). Libraries: AWS SDK for Java, AWS Lambda Java libraries and Jackson (Apache License 2.0), and JUnit (Eclipse Public License 2.0).
