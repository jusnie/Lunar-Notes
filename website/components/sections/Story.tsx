import { IndexCard } from '../ui/IndexCard'
import { Ledger, LedgerRow } from '../ui/Ledger'
import { Reveal } from '../ui/Reveal'
import { SectionHeading } from '../ui/SectionHeading'
import { Tape } from '../ui/Tape'
import { Signature } from './story/Signature'
import { Stamped } from './story/Stamped'
import { TickBox } from './story/TickBox'
import styles from './Story.module.css'

/** The owner's own note, as a letter on a notebook page beside a receipt for what a notebook costs. */
export function Story() {
  return (
    <section id="story" className={`section ${styles.story}`} aria-labelledby="story-title">
      <div className="wrap">
        <SectionHeading id="story-title" eyebrow="Owned and built by Yasuda, on OwlLuna by Owais Khan" title="A note from the maintainer" />

        <div className={styles.layout}>
          <Reveal className={styles.letter}>
            <article className={`print ${styles.sheet}`}>
              <Tape className={styles.tape} />
              <span className={styles.rule} aria-hidden="true" />
              <span className={`${styles.hole} ${styles.holeHead}`} aria-hidden="true" />
              <span className={`${styles.hole} ${styles.holeMiddle}`} aria-hidden="true" />
              <span className={`${styles.hole} ${styles.holeFoot}`} aria-hidden="true" />
              <div className={styles.head} aria-hidden="true" />

              <div className={`display-text ${styles.body}`}>
                <p>
                  When I was a student, there were only a handful of really good apps for taking notes by hand on an
                  iPad, Goodnotes and Notability among them. Every one of them wanted money: a subscription, or a
                  one-time fee if you were lucky. I used to wonder whether a free app could ever be as good as the paid
                  ones.
                </p>
                <p className={styles.noted}>
                  I wasn&rsquo;t the only one asking. Owais Khan, a developer who had the same question, answered it the
                  long way round: he built one, from scratch, and gave it away as OwlLuna, under the MIT License.
                  <TickBox ticked={false} className={`${styles.doodle} ${styles.doodleLast}`} />
                </p>
                <p>
                  I came across OwlLuna while looking for exactly that app, and found one already made: handwritten
                  notes for the iPad, no subscription, no ads, no account, and nothing collected about me. It was too
                  good to leave under a name of its own.
                </p>
                <p>So I took it up, with Owais&rsquo;s licence and his name kept in the README, and named it LunarNotes. The idea behind it was simple enough to fit on an index card:</p>

                <div className={styles.slot}>
                  <Tape color="sage" className={styles.slotTape} />
                  <IndexCard side={' '} className={styles.card}>
                    <ol role="list" className={styles.principles}>
                      <li>
                        <span className={styles.numeral} aria-hidden="true">1.</span>
                        <span>
                          <strong>Free.</strong> No subscription, no one-time fee, nothing to unlock.
                        </span>
                      </li>
                      <li>
                        <span className={styles.numeral} aria-hidden="true">2.</span>
                        <span>
                          <strong>Open source.</strong> Every line is on GitHub, so you don&rsquo;t have to take my
                          word for it.
                        </span>
                      </li>
                      <li>
                        <span className={styles.numeral} aria-hidden="true">3.</span>
                        <span>
                          <strong>No data collection.</strong> Your notes are yours. Nobody sees them, and frankly I
                          have enough of my own handwriting to decipher.
                        </span>
                      </li>
                    </ol>
                  </IndexCard>
                </div>

                <p className={styles.noted}>
                  <TickBox className={`${styles.doodle} ${styles.doodleFirst}`} delay={0.2} />
                  The app was the one I was looking for back then. LunarNotes is my attempt to keep it that way, and to
                  hand it on the way it came to me.
                </p>
                <div className={styles.signed}>
                  <Signature className={styles.signature} />
                </div>
              </div>
            </article>
          </Reveal>

          <Reveal className={styles.aside} delay={0.08}>
            <div className={styles.receipt}>
              <Stamped word="Free">
                <Ledger title="What a notebook costs">
                  <LedgerRow label="iPad">Bought.</LedgerRow>
                  <LedgerRow label="Apple Pencil">Bought. Charged, too.</LedgerRow>
                  <LedgerRow label="A notes app">A subscription. Or a one-time fee, if you were lucky.</LedgerRow>
                  <LedgerRow label="LunarNotes">Nothing.</LedgerRow>
                </Ledger>
              </Stamped>
            </div>
          </Reveal>
        </div>
      </div>
    </section>
  )
}
