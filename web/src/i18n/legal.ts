// The imprint, the privacy notice, the page about deleting an account and the house rules, in
// English and German. Like the front page they are drawn by the server and read without scripts.
//
// The privacy notice says only what the code does. Whoever changes what is stored, sent
// or kept in the browser changes the sentence about it here, in both languages, and the
// date in lib/legal.ts.
//
// A text can carry marks in curly brackets, which the page turns into links or numbers:
// {email} the address of whoever runs the site, {repository} the address of the code,
// {count} the number of catalogues a search asks, {signin|words} a link to the sign-in page,
// and {privacy|words}, {imprint|words}, {removal|words} or {rules|words} a link to that page with those words on it.

import type { Lang } from "./index.ts";

export type Block =
  /** A paragraph. */
  | { p: string }
  /** Points, one after the other. */
  | { list: string[] }
  /** Name, postal address and e-mail address of whoever runs the site, as far as they are filled in. */
  | { operator: true };

export interface Section {
  /** Stays the same in every language, so that a link to a section survives the language switch. */
  id: string;
  /** The question the section answers. */
  title: string;
  blocks: Block[];
}

export interface LegalPage {
  title: string;
  /** The title as the headline sets it: a long word may carry a place where it can break. */
  heading: string;
  /** For search engines and link previews. */
  description: string;
  lead: string;
  sections: Section[];
}

export interface LegalTexts {
  nav: { language: string; skip: string; home: string; contents: string; top: string };
  /** "%1$s" is the day. */
  asOf: string;
  /** What stands before the e-mail address. */
  email: string;
  imprint: LegalPage;
  privacy: LegalPage;
  removal: LegalPage;
  rules: LegalPage;
}

// A place where a word may break when the line is too short for it. Nothing is shown unless it breaks there.
const BREAK = String.fromCharCode(0xad);

const en: LegalTexts = {
  nav: { language: "Language", skip: "Skip to the text", home: "To the front page", contents: "On this page", top: "Back to the top" },
  asOf: "As of %1$s",
  email: "E-mail",
  imprint: {
    title: "Imprint",
    heading: "Imprint",
    description: "Who is behind Shelfmark, how to reach them, and where the book data comes from.",
    lead: "Who is behind Shelfmark, and how to reach them.",
    sections: [
      {
        id: "what",
        title: "What Shelfmark is",
        blocks: [
          {
            p: "Shelfmark is a reading tracker: an Android app and this website, for keeping a personal library on a shelf. It is a private, non-commercial project and open source under the MIT licence. The code is public: {repository}.",
          },
        ],
      },
      {
        id: "contact",
        title: "Contact",
        blocks: [{ operator: true }, { p: "Questions, corrections and complaints go to this address." }],
      },
      {
        id: "content",
        title: "Who answers for the content",
        blocks: [{ p: "Whoever is named under Contact answers for what this website says." }],
      },
      {
        id: "books",
        title: "Book data and covers",
        blocks: [
          {
            p: "Titles, authors, descriptions and cover pictures are not Shelfmark's own. They come from the catalogues it asks: Open Library, Google Books, Apple Books, lobid, the German National Library, K10plus and swisscovery. What they say can be incomplete or wrong, and Shelfmark passes it on as it comes.",
          },
        ],
      },
      {
        id: "data",
        title: "Your data",
        blocks: [{ p: "What happens to your data is in the {privacy|privacy notice}." }],
      },
    ],
  },
  privacy: {
    title: "Privacy notice",
    heading: "Privacy notice",
    description: "What the Shelfmark app and website store, where it goes, who can see it, and how to delete it. In plain words.",
    lead: "What Shelfmark does with data, in plain words. This page follows the questions people usually have, and says only what the app and the website really do.",
    sections: [
      {
        id: "who",
        title: "Who answers for my data?",
        blocks: [
          { p: "Shelfmark is a private, non-commercial project. Whoever runs this website and the server behind it answers for the data, and this is how to reach them:" },
          { operator: true },
          { p: "Write there with any question about your data." },
        ],
      },
      {
        id: "visit",
        title: "What happens when I just look at this website?",
        blocks: [
          {
            p: "The website is hosted by Vercel (Vercel Inc., USA). Like any web server, Vercel's servers see what your browser sends with every request: your IP address, the time, the address you asked for, and what the browser says about itself.",
          },
          {
            p: "Shelfmark itself sets no cookies. It has no analytics, no advertising and no trackers, and its pages keep no record of who visited. The fonts come from the website itself, not from another company's server.",
          },
          {
            p: "As long as you are not signed in, your browser talks to nobody but this website. The one exception is the download of the app: that button passes you on to GitHub, as described further down.",
          },
        ],
      },
      {
        id: "browser",
        title: "What does the website keep in my browser?",
        blocks: [
          { p: "No cookies, but a few entries in the storage your browser keeps for this website (local storage). They stay there until you clear the website's data in your browser:" },
          {
            list: [
              "the language you chose;",
              "once you are signed in: the sign-in itself, which holds your e-mail address and the keys that prove to the server who you are. Signing out removes it;",
              "the first eight signs of the number of the account that was last signed in here, so that a link that would sign you in as somebody else asks first. They say neither your name nor your address. Deleting the account removes them;",
              "the day of the last sign of life. Once a day the browser of a signed-in reader sends one to Shelfmark's database: a free database is put to sleep when nothing happens for a week. It writes down the time, adds one to a counter and says nothing about you;",
              "your theme with its colours and the wall behind your shelves, so that the page does not open in other colours first;",
              "a reading timer that is running, so that it survives a closed window. Signing out removes it;",
              "the books you put on the book cart, until you shelve them or take them off the cart, and how you set them to be shelved. None of it goes to your account. Signing out removes it;",
              "that you are 18, if you said so to see books for adults in the search. It stays in this browser and does not go to your account. Signing out removes it, and so does deleting the account;",
              "how each of your loans stood when this browser last looked, and when that was, which friends it has seen, and for which books it has told you that they are due, so that each piece of news is told once. Signing out removes it, and so does deleting the account;",
              "a fingerprint of what you last shared with friends, and when that was, so that the same shelf is not sent twice. It is a row of letters and digits from which nothing of it can be read. Signing out removes it, and so does deleting the account;",
              "your library and the shelves your friends share with you, as they were at your last visit, so that they need not be loaded anew each time. They lie in the database your browser keeps for this website (IndexedDB), and nothing of them is shown before the server has said that it is still the newest. Signing out removes them, and so does deleting the account, or somebody else signing in;",
              "the name you typed in when creating an account, kept under your e-mail address until your first sign-in puts it into your library;",
              "how often the card of the shelf has looked out from below, because it does so the first two times only;",
              "that you put the card about notifications away, if you did. It belongs to the browser, not to an account, and stays until you clear the website's data.",
            ],
          },
          { p: "For the length of one visit the website may also note a single word for the next page, for example that an account was just deleted. It is gone once that page has read it." },
          {
            p: "Notifications are shown only if you allow them, and the website asks only when you press the button for it. They are made by your browser itself, from what the open page finds when it looks for news: a friend asked for a book, answered or joined by your code, or a book is due. Nothing is sent to a push service, so nothing can be told while no tab of Shelfmark is open. The permission is kept by your browser, where you can take it back at any time.",
          },
        ],
      },
      {
        id: "account",
        title: "What is stored when I have an account?",
        blocks: [
          { p: "An account is optional in the app and needed for the website. With one, the following is kept on the server:" },
          {
            list: [
              "Your e-mail address and your password. Signing in is done by the sign-in service of Supabase. According to Supabase the password is kept there in hashed form only. Shelfmark's own code passes it on when you type it and never stores it. For each sign-in the service also keeps the time, the IP address and what the browser or phone says about itself.",
              "A name, if you give one, and a friend code that is made for you. Also the time the account was set up, and the time it was last in touch with the server.",
              "Your whole library, as one document that only you get: books with your ratings, reviews and reading dates, lists, notes, quotes, reading sessions, goals, purchases with price and shop, the ornaments on your shelf, your themes and your settings.",
              "Up to ten earlier versions of that library, so that a mistake can be undone: a few from the last hours and one for each of the last days on which it changed. Only you can list them and bring one back. What you delete from your library can therefore still be in an earlier version, until newer versions have taken its place or the account is deleted.",
              "The last fifty small changes to it, so that your other devices only have to fetch what is new. A word that you wrote and took back can be among them until newer changes have taken its place.",
              "Who your friends are, and for each of them since when, and whether they came by your code or you by theirs.",
              "Whom you have blocked, with their name at that moment and the day. They are not told.",
              "If you report somebody: who reported whom, the reason, what you wrote, and what there was to see (the name, the review or the note). Only the person who runs Shelfmark reads it. It is deleted 90 days after it was dealt with, and when either of the two accounts is deleted.",
              "Cover photos you upload. They are kept as files, and a picture can be loaded by anybody who has its full address, without signing in. That is how friends get to see the covers on a shared shelf. The address is long and random, so it cannot be guessed. A picture is removed once neither your library nor one of its earlier versions shows it any more. The app looks after that about once a week. If you only use the website, it can stay until you delete the account.",
            ],
          },
          {
            p: "Database, sign-in and file storage are one project at Supabase (Supabase Inc., USA). The tables cannot be reached from outside. The app and the website can only call a fixed set of functions, and each of them acts for the signed-in account and for nobody else.",
          },
        ],
      },
      {
        id: "friends",
        title: "What do friends see?",
        blocks: [
          {
            p: "Whoever enters your friend code is connected with you at once, in both directions. There is no step in which you accept, so the app and the website tell you when somebody joined that way. Give the code only to people you want as friends. You can get a new code at any time, which makes the old one useless, and you can remove a friend.",
          },
          {
            p: "Friends see your name and the part of your library you share: your books with title, author, ISBN, cover, description, format and number of pages, whether you own them and whether they can be borrowed. Reading status and lists are included only if you switch that on, and so are ratings, reviews and reading dates. Books you do not own are shared only together with the reading status. Notes, quotes, reading sessions, goals and purchases are never shared.",
          },
        ],
      },
      {
        id: "loans",
        title: "What is kept when I lend or borrow a book?",
        blocks: [
          {
            p: "A loan between you and a friend is one record on the server that the two of you read, and nobody else: who lends and who borrows, the title, author, ISBN, cover address, number of pages and format of the book as the borrower saw them when asking, the note that came with the question, the day the book is wanted back by, the moment of each step (asked, yes, handed over, received, given back, closed), and the reason given with a no.",
          },
          {
            p: "While a book is out, it also stands in the borrower's own library, as borrowed from the lender by name, and the lender's copy carries the borrower's name. After the return the lender's copy is at home again. The borrower's copy stays in their library as read and not theirs, still with the lender's name on it, until they delete it.",
          },
          {
            p: "A loan that is over can be put away by each of you. Once both have done so, the record is deleted the next time the daily sign of life arrives. It is deleted as well when one of the two accounts is deleted. A loan that is still running stays until it has ended. Removing a friend deletes no loan: questions nobody answered yet end with it, and a book that is reserved or out stays a loan until it is back.",
          },
        ],
      },
      {
        id: "mail",
        title: "Which mails will I get?",
        blocks: [
          {
            p: "Two kinds, and only when you cause them: one to confirm your e-mail address when you create an account, and one with a link for a new password when you ask for it. The sign-in service of Supabase writes them, and Infomaniak (Infomaniak Network SA, Switzerland), where the mail of this website is hosted, delivers them. So Infomaniak sees your e-mail address and the mail. Shelfmark sends no newsletter and no other mail.",
          },
          { p: "What you write to {email} arrives at Infomaniak as well, and stays in that mailbox until it is deleted." },
        ],
      },
      {
        id: "lookup",
        title: "What happens when I look up a book?",
        blocks: [
          {
            p: "On the website, a search or an ISBN goes to the website's own server first and from there to {count} catalogues: Open Library, Google Books, Apple Books, lobid, the German National Library, K10plus and swisscovery. They get what you searched for, the language, and in the case of Apple Books the country your browser names. They do not get your IP address: the question reaches them from the website's server.",
          },
          {
            p: "Cover pictures are a different matter. Your browser loads them straight from wherever the catalogue keeps them, so those servers see your IP address, and they could set cookies of their own. The website tells the browser not to say which page the picture is for.",
          },
          {
            p: "The download of the app comes from GitHub (GitHub Inc., USA). The button on this website passes you on to the file there, and from then on you are dealing with GitHub's servers.",
          },
        ],
      },
      {
        id: "app",
        title: "What about the Android app?",
        blocks: [
          { p: "Without an account, your library stays on the phone. With an account, the app keeps it in step with the server, and everything under “What is stored when I have an account?” applies." },
          {
            list: [
              "The app asks the same catalogues, but directly from the phone, and loads cover pictures from them. So they see the phone's IP address and what you searched for.",
              "If you say that you are 18, to see books for adults in the search, only the app on this phone remembers it. Signing out makes it forget.",
              "The camera is used to read a barcode, to read a quote off a page, and to photograph a cover. Barcodes and text are read on the phone, and those pictures are not sent anywhere. Reading text uses Google's ML Kit, which is built into the app. According to Google, ML Kit sends usage and diagnostic figures about itself to Google. A photographed cover is uploaded if you have an account, as described above.",
              "About once a day the app sends a short sign of life to the server, with or without an account, so that the free database is not put to sleep. It carries nothing about you.",
              "Notifications are made on the phone itself. No push service is involved.",
            ],
          },
        ],
      },
      {
        id: "abroad",
        title: "Does my data leave Switzerland or the EU?",
        blocks: [
          { p: "Yes, it can. Vercel, Supabase and GitHub are companies based in the USA, and what they handle for Shelfmark can be processed there." },
          { p: "This notice promises no particular safeguard for that. If it matters to you: the app works without an account, and then your library does not leave the phone." },
        ],
      },
      {
        id: "delete",
        title: "How long is it kept, and how do I delete it?",
        blocks: [
          { p: "Your account and your library are kept until you delete the account. There is no time limit after which they go by themselves. How to do it, step by step: {removal|Delete your account}." },
          {
            p: "Deleting the account, in the app or in the settings of the website, removes your library and its earlier versions, every cover photo you uploaded, what you shared with friends, your loans, your connections to friends, and the sign-in itself. Should the server not let the sign-in be removed along with the rest, the website tells you so. Should a cover photo not let itself be removed, with its book or with the account, nothing tells you: it stays on the server, and nothing points at it any more. Whoever runs the server can remove both by hand: write to the address above.",
          },
          { p: "A copy of your library on a phone stays on that phone until you remove it there. So does what a friend's own library says about a book they lent to you or borrowed from you: your name on that book stays with them. And the shelf you shared stays on the phone of a friend who is signed out of the app." },
          { p: "The backup in the settings is the export of your own data: one file with all of it." },
        ],
      },
      {
        id: "rights",
        title: "What are my rights?",
        blocks: [
          {
            p: "You can ask what is stored about you, have it corrected or deleted, and get it as a file. Much of that you can do yourself: you can change everything in your library, the backup is the file, and deleting the account deletes it. For anything else, write to {email}.",
          },
          {
            p: "You can also complain to a data protection authority: in Switzerland the Federal Data Protection and Information Commissioner (FDPIC), in the EU the authority of your country. The laws behind these rights are the Swiss Federal Act on Data Protection and the General Data Protection Regulation of the EU (GDPR).",
          },
        ],
      },
    ],
  },
  removal: {
    title: "Delete your account",
    heading: "Delete your account",
    description: "How to delete a Shelfmark account and everything stored with it: in the app, on the website or by mail.",
    lead: "How to delete your Shelfmark account, and what goes with it. It takes effect at once, and nobody has to approve it.",
    sections: [
      {
        id: "app",
        title: "In the app",
        blocks: [{ list: ["Open Shelfmark. On the shelf, tap the card “Shelf” at the lower edge, then “Settings”.", "Scroll down to “Account” and tap “Delete account”.", "Confirm with “Delete for good”."] }],
      },
      {
        id: "web",
        title: "On this website, without the app",
        blocks: [
          { list: ["{signin|Sign in} with the e-mail address and the password of the account.", "Open the settings and choose “Delete account” under “Account”.", "Tick the box and confirm."] },
          { p: "If you cannot sign in, have a new password sent to you from the sign-in page. If that does not help either, write to {email} from the address of the account, and it is deleted by hand." },
        ],
      },
      {
        id: "gone",
        title: "What is deleted",
        blocks: [{ p: "Your e-mail address and your password, your name, your library with its earlier versions, every cover photo you uploaded, what you shared with friends, your loans, your connections to friends, whom you blocked and what you reported." }],
      },
      {
        id: "stays",
        title: "What stays",
        blocks: [
          { p: "On the server: nothing. Should something ever refuse to be deleted, write to {email}, and it is removed by hand." },
          { p: "A copy of your library on a phone stays on that phone until you remove it there. So does what a friend's own library says about a book one of you lent to the other. More about it is in the {privacy|privacy notice}." },
        ],
      },
      {
        id: "part",
        title: "Deleting only a part",
        blocks: [{ p: "Books, lists, quotes, notes, reading sessions and cover photos can be deleted one by one, in the app and on the website, without deleting the account." }],
      },
    ],
  },
  rules: {
    title: "House rules",
    heading: "House rules",
    description: "What has no place among friends on Shelfmark, and what you can do about it.",
    lead: "On Shelfmark you show friends your shelf. These rules are about everything other people can see of you: your name, your lists, your reviews and the notes that go with a loan. With an account you accept them.",
    sections: [
      {
        id: "no",
        title: "What has no place here",
        blocks: [
          {
            list: [
              "Insults, harassment and threats.",
              "Hate against people for where they come from, what they believe, whom they love or who they are.",
              "Sexual content about minors, always and without exception, and sexual content sent to somebody who did not ask for it.",
              "Spam, fraud and everything else that is against the law.",
              "Pretending to be somebody else.",
              "Private details of other people, and pictures you may not share.",
            ],
          },
          { p: "Books are books. A brutal thriller or an erotic novel on your shelf breaks no rule, and neither does an honest, scathing review." },
        ],
      },
      {
        id: "block",
        title: "Blocking somebody",
        blocks: [{ p: "On the friends page, in the menu next to the name. Your connection ends, the other person cannot connect with you again and is not told." }],
      },
      {
        id: "report",
        title: "Reporting something",
        blocks: [
          {
            p: "In the same menu, at a book on a friend's shelf and at a loan. The report goes to the person who runs Shelfmark, together with what there was to see. Every report is looked at. What breaks these rules is deleted, in serious cases the whole account.",
          },
          { p: "You can also write to {email}." },
        ],
      },
    ],
  },
};

const de: LegalTexts = {
  nav: { language: "Sprache", skip: "Zum Text springen", home: "Zur Startseite", contents: "Auf dieser Seite", top: "Zurück nach oben" },
  asOf: "Stand: %1$s",
  email: "E-Mail",
  imprint: {
    title: "Impressum",
    heading: "Impressum",
    description: "Wer hinter Shelfmark steht, wie diese Person zu erreichen ist und woher die Buchdaten kommen.",
    lead: "Wer hinter Shelfmark steht, und wie diese Person zu erreichen ist.",
    sections: [
      {
        id: "what",
        title: "Was Shelfmark ist",
        blocks: [
          {
            p: "Shelfmark ist ein Lesetagebuch: eine Android-App und diese Website, mit denen man die eigene Bibliothek auf ein Regal stellt. Es ist ein privates, nicht kommerzielles Projekt und Open Source unter der MIT-Lizenz. Der Code ist öffentlich: {repository}.",
          },
        ],
      },
      {
        id: "contact",
        title: "Kontakt",
        blocks: [{ operator: true }, { p: "Fragen, Korrekturen und Beschwerden gehen an diese Adresse." }],
      },
      {
        id: "content",
        title: "Verantwortlich für den Inhalt",
        blocks: [{ p: "Für das, was auf dieser Website steht, ist verantwortlich, wer unter Kontakt genannt ist." }],
      },
      {
        id: "books",
        title: "Buchdaten und Cover",
        blocks: [
          {
            p: "Titel, Autoren, Beschreibungen und Cover-Bilder stammen nicht von Shelfmark, sondern aus den Katalogen, die es befragt: Open Library, Google Books, Apple Books, lobid, Deutsche Nationalbibliothek, K10plus und swisscovery. Was sie liefern, kann unvollständig oder falsch sein, und Shelfmark gibt es so weiter, wie es kommt.",
          },
        ],
      },
      {
        id: "data",
        title: "Deine Daten",
        blocks: [{ p: "Was mit deinen Daten geschieht, steht in der {privacy|Datenschutzerklärung}." }],
      },
    ],
  },
  privacy: {
    title: "Datenschutzerklärung",
    heading: `Datenschutz${BREAK}erklärung`,
    description: "Was die App und die Website von Shelfmark speichern, wohin es geht, wer es sehen kann und wie man es löscht. In einfachen Worten.",
    lead: "Was Shelfmark mit Daten macht, in einfachen Worten. Diese Seite folgt den Fragen, die man sich dazu meistens stellt, und sagt nur, was App und Website wirklich tun.",
    sections: [
      {
        id: "who",
        title: "Wer ist für meine Daten verantwortlich?",
        blocks: [
          { p: "Shelfmark ist ein privates, nicht kommerzielles Projekt. Verantwortlich für die Daten ist, wer diese Website und den Server dahinter betreibt. So ist diese Person zu erreichen:" },
          { operator: true },
          { p: "Schreib dorthin, wenn du eine Frage zu deinen Daten hast." },
        ],
      },
      {
        id: "visit",
        title: "Was passiert, wenn ich mir die Website nur ansehe?",
        blocks: [
          {
            p: "Die Website liegt bei Vercel (Vercel Inc., USA). Wie jeder Webserver sehen die Server von Vercel, was dein Browser bei jeder Anfrage mitschickt: deine IP-Adresse, die Uhrzeit, die aufgerufene Adresse und was der Browser über sich sagt.",
          },
          {
            p: "Shelfmark selbst setzt keine Cookies. Es gibt keine Analyse, keine Werbung und keine Tracker, und die Seiten führen nicht Buch darüber, wer sie besucht hat. Die Schriften kommen von der Website selbst, nicht vom Server einer anderen Firma.",
          },
          {
            p: "Solange du nicht angemeldet bist, spricht dein Browser mit niemandem ausser dieser Website. Die eine Ausnahme ist der Download der App: Dieser Knopf reicht dich an GitHub weiter, wie weiter unten beschrieben.",
          },
        ],
      },
      {
        id: "browser",
        title: "Was legt die Website in meinem Browser ab?",
        blocks: [
          { p: "Keine Cookies, aber ein paar Einträge im Speicher, den dein Browser für diese Website führt (Local Storage). Sie bleiben dort, bis du die Daten der Website im Browser löschst:" },
          {
            list: [
              "die Sprache, die du gewählt hast;",
              "sobald du angemeldet bist: die Anmeldung selbst, mit deiner E-Mail-Adresse und den Schlüsseln, die dem Server beweisen, wer du bist. Beim Abmelden wird sie entfernt;",
              "die ersten acht Zeichen der Nummer des Kontos, das hier zuletzt angemeldet war, damit ein Link, der dich als jemand anderen anmelden würde, zuerst fragt. Sie verraten weder deinen Namen noch deine Adresse. Beim Löschen des Kontos werden sie entfernt;",
              "den Tag des letzten Lebenszeichens. Einmal am Tag schickt der Browser einer angemeldeten Person eines an die Datenbank von Shelfmark: Eine kostenlose Datenbank wird schlafen gelegt, wenn eine Woche lang nichts passiert. Es schreibt die Uhrzeit auf, zählt einen Zähler um eins hoch und sagt nichts über dich;",
              "dein Design mit seinen Farben und die Wand hinter deinen Regalen, damit die Seite nicht zuerst in anderen Farben aufgeht;",
              "einen laufenden Lese-Timer, damit er ein geschlossenes Fenster übersteht. Beim Abmelden wird er entfernt;",
              "die Bücher, die du auf den Bücherwagen gelegt hast, bis du sie einräumst oder vom Wagen nimmst, und wie du sie einräumen willst. Nichts davon geht an dein Konto. Beim Abmelden wird es entfernt;",
              "dass du 18 bist, falls du das gesagt hast, um in der Suche Bücher für Erwachsene zu sehen. Es bleibt in diesem Browser und geht nicht an dein Konto. Beim Abmelden wird es entfernt, beim Löschen des Kontos ebenso;",
              "wie jede deiner Ausleihen stand, als dieser Browser zuletzt nachgesehen hat, und wann das war, welche Freunde er schon gesehen hat und für welche Bücher er dir gesagt hat, dass sie fällig sind, damit jede Neuigkeit einmal gemeldet wird. Beim Abmelden wird das entfernt, beim Löschen des Kontos ebenso;",
              "einen Fingerabdruck dessen, was du zuletzt mit Freunden geteilt hast, und wann das war, damit dasselbe Regal nicht zweimal gesendet wird. Das ist eine Reihe von Buchstaben und Ziffern, aus der sich nichts davon herauslesen lässt. Beim Abmelden wird er entfernt, beim Löschen des Kontos ebenso;",
              "deine Bibliothek und die Regale, die deine Freunde mit dir teilen, so wie sie bei deinem letzten Besuch waren, damit sie nicht jedes Mal neu geladen werden müssen. Sie liegen in der Datenbank, die dein Browser für diese Website führt (IndexedDB), und nichts davon wird gezeigt, bevor der Server gesagt hat, dass es noch das Neueste ist. Beim Abmelden werden sie entfernt, beim Löschen des Kontos ebenso und auch, wenn sich jemand anders anmeldet;",
              "den Namen, den du beim Erstellen des Kontos eingetippt hast, abgelegt unter deiner E-Mail-Adresse, bis ihn die erste Anmeldung in deine Bibliothek schreibt;",
              "wie oft die Karte des Regals von unten hervorgeschaut hat, denn das tut sie nur die ersten zwei Male;",
              "dass du die Karte zu den Mitteilungen weggelegt hast, falls du das getan hast. Das gehört zum Browser, nicht zu einem Konto, und bleibt, bis du die Daten der Website löschst.",
            ],
          },
          { p: "Für die Dauer eines Besuchs merkt sich die Website manchmal ein einzelnes Wort für die nächste Seite, zum Beispiel dass gerade ein Konto gelöscht wurde. Es ist weg, sobald diese Seite es gelesen hat." },
          {
            p: "Mitteilungen gibt es nur, wenn du sie erlaubst, und die Website fragt nur, wenn du den Knopf dafür drückst. Dein Browser macht sie selbst, aus dem, was die offene Seite findet, wenn sie nach Neuigkeiten schaut: Jemand hat nach einem Buch gefragt, geantwortet oder ist über deinen Code dazugekommen, oder ein Buch ist fällig. An einen Push-Dienst wird nichts geschickt, darum kann nichts gemeldet werden, solange kein Tab von Shelfmark offen ist. Die Erlaubnis liegt bei deinem Browser, wo du sie jederzeit zurücknehmen kannst.",
          },
        ],
      },
      {
        id: "account",
        title: "Was wird gespeichert, wenn ich ein Konto habe?",
        blocks: [
          { p: "In der App ist ein Konto freiwillig, für die Website braucht es eines. Mit Konto liegt Folgendes auf dem Server:" },
          {
            list: [
              "Deine E-Mail-Adresse und dein Passwort. Die Anmeldung läuft über den Anmeldedienst von Supabase. Laut Supabase liegt das Passwort dort nur als Hash vor. Der Code von Shelfmark reicht es beim Eintippen weiter und speichert es nie. Zu jeder Anmeldung hält der Dienst ausserdem die Zeit, die IP-Adresse und das fest, was der Browser oder das Handy über sich sagt.",
              "Ein Name, wenn du einen angibst, und ein Freundescode, der für dich erzeugt wird. Dazu der Zeitpunkt, an dem das Konto eingerichtet wurde, und der Zeitpunkt des letzten Kontakts mit dem Server.",
              "Deine ganze Bibliothek als ein Dokument, das nur du bekommst: Bücher mit deinen Bewertungen, Rezensionen und Lesedaten, Listen, Notizen, Zitate, Lesesitzungen, Ziele, Käufe mit Preis und Laden, die Deko auf deinem Regal, deine Designs und deine Einstellungen.",
              "Bis zu zehn frühere Stände dieser Bibliothek, damit sich ein Fehler rückgängig machen lässt: einige aus den letzten Stunden und je einer der letzten Tage, an denen sie sich geändert hat. Nur du kannst sie auflisten und einen zurückholen. Was du aus deiner Bibliothek löschst, kann darum noch in einem früheren Stand stehen, bis neuere Stände an seine Stelle getreten sind oder das Konto gelöscht wird.",
              "Die letzten fünfzig kleinen Änderungen daran, damit deine anderen Geräte nur holen müssen, was neu ist. Ein Wort, das du geschrieben und wieder gestrichen hast, kann darunter sein, bis neuere Änderungen an seine Stelle getreten sind.",
              "Mit wem du befreundet bist, jeweils seit wann, und ob die Person über deinen Code dazugekommen ist oder du über ihren.",
              "Wen du blockiert hast, mit dem Namen von damals und dem Tag. Die Person erfährt es nicht.",
              "Wenn du jemanden meldest: wer wen gemeldet hat, der Grund, was du dazu schreibst und was zu sehen war (der Name, die Rezension oder die Notiz). Das liest nur die Person, die Shelfmark betreibt. Es wird 90 Tage nach der Bearbeitung gelöscht, und auch, wenn eines der beiden Konten gelöscht wird.",
              "Cover-Fotos, die du hochlädst. Sie liegen als Dateien vor, und ein Bild kann laden, wer seine vollständige Adresse hat, ohne Anmeldung. So sehen Freunde die Cover eines geteilten Regals. Die Adresse ist lang und zufällig, erraten lässt sie sich nicht. Ein Bild wird entfernt, sobald weder deine Bibliothek noch einer ihrer früheren Stände es zeigt. Die App sieht etwa einmal in der Woche danach. Wenn du nur die Website benutzt, kann es bleiben, bis du das Konto löschst.",
            ],
          },
          {
            p: "Datenbank, Anmeldung und Dateiablage sind ein Projekt bei Supabase (Supabase Inc., USA). Die Tabellen sind von aussen nicht erreichbar. App und Website können nur eine feste Reihe von Funktionen aufrufen, und jede davon handelt für das angemeldete Konto und für niemanden sonst.",
          },
        ],
      },
      {
        id: "friends",
        title: "Was sehen Freunde?",
        blocks: [
          {
            p: "Wer deinen Freundescode eingibt, ist sofort mit dir verbunden, in beide Richtungen. Einen Schritt, in dem du zustimmst, gibt es nicht, darum sagen dir App und Website, wenn jemand so dazugekommen ist. Gib den Code nur Leuten, die du als Freunde haben willst. Du kannst jederzeit einen neuen Code holen, der alte gilt dann nicht mehr, und du kannst Freunde entfernen.",
          },
          {
            p: "Freunde sehen deinen Namen und den Teil deiner Bibliothek, den du teilst: deine Bücher mit Titel, Autor, ISBN, Cover, Beschreibung, Format und Seitenzahl, ob sie dir gehören und ob man sie ausleihen kann. Lesestatus und Listen sind nur dabei, wenn du das einschaltest, ebenso Bewertungen, Rezensionen und Lesedaten. Bücher, die dir nicht gehören, werden nur zusammen mit dem Lesestatus geteilt. Notizen, Zitate, Lesesitzungen, Ziele und Käufe werden nie geteilt.",
          },
        ],
      },
      {
        id: "loans",
        title: "Was wird gespeichert, wenn ich ein Buch verleihe oder ausleihe?",
        blocks: [
          {
            p: "Eine Ausleihe zwischen dir und jemandem, mit dem du befreundet bist, ist ein Eintrag auf dem Server, den ihr beide lest und sonst niemand: wer verleiht und wer ausleiht, Titel, Autor, ISBN, Cover-Adresse, Seitenzahl und Format des Buchs, so wie sie beim Fragen zu sehen waren, die Nachricht, die mit der Frage kam, der Tag, bis zu dem das Buch zurück sein soll, der Zeitpunkt jedes Schritts (gefragt, zugesagt, übergeben, erhalten, zurückgegeben, abgeschlossen) und der Grund, der mit einem Nein genannt wurde.",
          },
          {
            p: "Solange ein Buch unterwegs ist, steht es auch in der eigenen Bibliothek der Person, die es ausleiht: als ausgeliehen, mit dem Namen der Person, die es verleiht. Deren Exemplar trägt so lange den Namen der Person, die es hat. Nach der Rückgabe steht das verliehene Exemplar wieder zu Hause. Das ausgeliehene bleibt in der anderen Bibliothek stehen, als gelesen und nicht das eigene, weiterhin mit dem Namen darauf, bis es dort gelöscht wird.",
          },
          {
            p: "Eine beendete Ausleihe kann jede der beiden Seiten weglegen. Haben das beide getan, wird der Eintrag gelöscht, sobald das nächste tägliche Lebenszeichen eintrifft. Gelöscht wird er auch, wenn eines der beiden Konten gelöscht wird. Eine laufende Ausleihe bleibt, bis sie beendet ist. Wer eine Freundschaft beendet, löscht damit keine Ausleihe: Fragen, auf die noch niemand geantwortet hat, enden damit, und ein Buch, das reserviert oder unterwegs ist, bleibt eine Ausleihe, bis es zurück ist.",
          },
        ],
      },
      {
        id: "mail",
        title: "Welche Mails bekomme ich?",
        blocks: [
          {
            p: "Zwei Arten, und nur, wenn du sie auslöst: eine zur Bestätigung deiner E-Mail-Adresse, wenn du ein Konto erstellst, und eine mit einem Link für ein neues Passwort, wenn du danach fragst. Der Anmeldedienst von Supabase schreibt sie, und Infomaniak (Infomaniak Network SA, Schweiz), wo die Mails dieser Website liegen, stellt sie zu. Infomaniak sieht also deine E-Mail-Adresse und die Mail. Einen Newsletter oder andere Mails gibt es von Shelfmark nicht.",
          },
          { p: "Auch was du an {email} schreibst, kommt bei Infomaniak an und bleibt in diesem Postfach, bis es gelöscht wird." },
        ],
      },
      {
        id: "lookup",
        title: "Was passiert, wenn ich ein Buch nachschlage?",
        blocks: [
          {
            p: "Auf der Website geht eine Suche oder eine ISBN zuerst an den eigenen Server der Website und von dort an {count} Kataloge: Open Library, Google Books, Apple Books, lobid, Deutsche Nationalbibliothek, K10plus und swisscovery. Sie erfahren, wonach du gesucht hast, die Sprache und bei Apple Books das Land, das dein Browser nennt. Deine IP-Adresse erfahren sie nicht: Die Frage kommt bei ihnen vom Server der Website an.",
          },
          {
            p: "Bei Cover-Bildern ist es anders. Dein Browser lädt sie direkt von dort, wo der Katalog sie bereithält. Diese Server sehen deine IP-Adresse und könnten eigene Cookies setzen. Die Website weist den Browser an, nicht mitzuteilen, für welche Seite das Bild ist.",
          },
          {
            p: "Der Download der App kommt von GitHub (GitHub Inc., USA). Der Knopf auf dieser Website leitet dich zur Datei dort weiter, und ab dann hast du es mit den Servern von GitHub zu tun.",
          },
        ],
      },
      {
        id: "app",
        title: "Und die Android-App?",
        blocks: [
          { p: "Ohne Konto bleibt deine Bibliothek auf dem Handy. Mit Konto hält die App sie mit dem Server im Gleichschritt, und es gilt alles unter «Was wird gespeichert, wenn ich ein Konto habe?»." },
          {
            list: [
              "Die App fragt dieselben Kataloge, aber direkt vom Handy aus, und lädt Cover-Bilder von ihnen. Sie sehen also die IP-Adresse des Handys und wonach du gesucht hast.",
              "Wenn du sagst, dass du 18 bist, um in der Suche Bücher für Erwachsene zu sehen, merkt sich das nur die App auf diesem Handy. Beim Abmelden vergisst sie es.",
              "Die Kamera wird gebraucht, um einen Strichcode zu lesen, ein Zitat von einer Buchseite abzulesen und ein Cover zu fotografieren. Strichcodes und Text werden auf dem Handy gelesen, und diese Bilder werden nirgendwohin gesendet. Für das Lesen von Text nutzt die App das ML Kit von Google, das in die App eingebaut ist. Laut Google sendet das ML Kit Nutzungs- und Diagnosezahlen über sich selbst an Google. Ein fotografiertes Cover wird hochgeladen, wenn du ein Konto hast, wie oben beschrieben.",
              "Etwa einmal am Tag schickt die App ein kurzes Lebenszeichen an den Server, mit oder ohne Konto, damit die kostenlose Datenbank nicht schlafen gelegt wird. Es enthält nichts über dich.",
              "Benachrichtigungen entstehen auf dem Handy selbst. Ein Push-Dienst ist nicht beteiligt.",
            ],
          },
        ],
      },
      {
        id: "abroad",
        title: "Verlassen meine Daten die Schweiz oder die EU?",
        blocks: [
          { p: "Ja, das kann sein. Vercel, Supabase und GitHub sind Firmen mit Sitz in den USA, und was sie für Shelfmark verarbeiten, kann dort verarbeitet werden." },
          { p: "Diese Erklärung verspricht dafür keine besondere Absicherung. Wenn dir das wichtig ist: Die App funktioniert ohne Konto, und dann verlässt deine Bibliothek das Handy nicht." },
        ],
      },
      {
        id: "delete",
        title: "Wie lange bleibt es gespeichert, und wie lösche ich es?",
        blocks: [
          { p: "Dein Konto und deine Bibliothek bleiben, bis du das Konto löschst. Eine Frist, nach der sie von selbst verschwinden, gibt es nicht. Wie es geht, Schritt für Schritt: {removal|Konto löschen}." },
          {
            p: "Das Löschen des Kontos, in der App oder in den Einstellungen der Website, entfernt deine Bibliothek und ihre früheren Stände, alle Cover-Fotos, die du hochgeladen hast, was du mit Freunden geteilt hast, deine Ausleihen, deine Verbindungen zu Freunden und die Anmeldung selbst. Sollte der Server die Anmeldung nicht zusammen mit dem Rest entfernen lassen, sagt dir die Website das. Lässt sich ein Cover-Foto einmal nicht entfernen, mit seinem Buch oder mit dem Konto, sagt dir das niemand: Es bleibt auf dem Server liegen, und nichts verweist mehr darauf. Wer den Server betreibt, kann beides von Hand entfernen: Schreib an die Adresse oben.",
          },
          { p: "Eine Kopie deiner Bibliothek auf einem Handy bleibt auf diesem Handy, bis du sie dort entfernst. Ebenso bleibt, was die Bibliothek von jemand anderem über ein Buch sagt, das ihr einander geliehen habt: Dein Name auf diesem Buch bleibt dort stehen. Und das Regal, das du geteilt hast, bleibt auf dem Handy von Freunden, die in der App abgemeldet sind." },
          { p: "Das Backup in den Einstellungen ist der Export deiner eigenen Daten: eine Datei mit allem." },
        ],
      },
      {
        id: "rights",
        title: "Welche Rechte habe ich?",
        blocks: [
          {
            p: "Du kannst fragen, was über dich gespeichert ist, es berichtigen oder löschen lassen und es als Datei bekommen. Vieles davon kannst du selbst: Alles in deiner Bibliothek kannst du ändern, das Backup ist die Datei, und das Löschen des Kontos löscht sie. Für alles andere schreib an {email}.",
          },
          {
            p: "Du kannst dich auch bei einer Datenschutzbehörde beschweren: in der Schweiz beim Eidgenössischen Datenschutz- und Öffentlichkeitsbeauftragten (EDÖB), in der EU bei der Behörde deines Landes. Die Gesetze hinter diesen Rechten sind das Schweizer Datenschutzgesetz (DSG) und die Datenschutz-Grundverordnung der EU (DSGVO).",
          },
        ],
      },
    ],
  },
  removal: {
    title: "Konto löschen",
    heading: "Konto löschen",
    description: "Wie man ein Shelfmark-Konto und alles löscht, was dazu gespeichert ist: in der App, auf der Website oder per Mail.",
    lead: "Wie du dein Shelfmark-Konto löschst und was damit verschwindet. Es gilt sofort, und niemand muss es bewilligen.",
    sections: [
      {
        id: "app",
        title: "In der App",
        blocks: [{ list: ["Öffne Shelfmark. Tippe beim Regal auf die Karte «Regal» am unteren Rand, dann auf «Einstellungen».", "Scrolle zu «Konto» und tippe auf «Konto löschen».", "Bestätige mit «Endgültig löschen»."] }],
      },
      {
        id: "web",
        title: "Auf dieser Website, ohne die App",
        blocks: [
          { list: ["{signin|Melde dich an}, mit der E-Mail-Adresse und dem Passwort des Kontos.", "Öffne die Einstellungen und wähle unter «Konto» den Punkt «Konto löschen».", "Setz das Häkchen und bestätige."] },
          { p: "Kannst du dich nicht anmelden, lass dir auf der Anmeldeseite ein neues Passwort schicken. Hilft auch das nicht, schreib von der Adresse des Kontos aus an {email}, dann wird es von Hand gelöscht." },
        ],
      },
      {
        id: "gone",
        title: "Was gelöscht wird",
        blocks: [{ p: "Deine E-Mail-Adresse und dein Passwort, dein Name, deine Bibliothek mit ihren früheren Ständen, alle Cover-Fotos, die du hochgeladen hast, was du mit Freunden geteilt hast, deine Ausleihen, deine Verbindungen zu Freunden, wen du blockiert und was du gemeldet hast." }],
      },
      {
        id: "stays",
        title: "Was bleibt",
        blocks: [
          { p: "Auf dem Server: nichts. Sollte sich etwas einmal nicht löschen lassen, schreib an {email}, dann wird es von Hand entfernt." },
          { p: "Eine Kopie deiner Bibliothek auf einem Handy bleibt auf diesem Handy, bis du sie dort entfernst. Ebenso bleibt, was die Bibliothek von jemand anderem über ein Buch sagt, das ihr einander geliehen habt. Mehr dazu steht in der {privacy|Datenschutzerklärung}." },
        ],
      },
      {
        id: "part",
        title: "Nur einen Teil löschen",
        blocks: [{ p: "Bücher, Listen, Zitate, Notizen, Lesesitzungen und Cover-Fotos kannst du einzeln löschen, in der App und auf der Website, ohne das Konto zu löschen." }],
      },
    ],
  },
  rules: {
    title: "Hausregeln",
    heading: "Hausregeln",
    description: "Was unter Freunden auf Shelfmark nichts verloren hat und was du dagegen tun kannst.",
    lead: "Auf Shelfmark zeigst du Freunden dein Regal. Diese Regeln gelten für alles, was andere von dir sehen: deinen Namen, deine Listen, deine Rezensionen und die Notizen zu einer Ausleihe. Mit einem Konto nimmst du sie an.",
    sections: [
      {
        id: "no",
        title: "Was hier nichts verloren hat",
        blocks: [
          {
            list: [
              "Beleidigungen, Belästigung und Drohungen.",
              "Hass gegen Menschen wegen ihrer Herkunft, ihres Glaubens, ihrer Liebe oder weil sie sind, wer sie sind.",
              "Sexuelle Inhalte mit Minderjährigen, immer und ohne Ausnahme, und sexuelle Inhalte an Leute, die nicht danach gefragt haben.",
              "Spam, Betrug und alles andere, was verboten ist.",
              "Sich als jemand anderes ausgeben.",
              "Private Angaben über andere und Bilder, die du nicht teilen darfst.",
            ],
          },
          { p: "Bücher sind Bücher. Ein brutaler Thriller oder ein erotischer Roman in deinem Regal verstösst gegen keine Regel, und eine ehrliche, vernichtende Rezension auch nicht." },
        ],
      },
      {
        id: "block",
        title: "Jemanden blockieren",
        blocks: [{ p: "Auf der Seite «Freunde», im Menü neben dem Namen. Eure Verbindung endet, die andere Person kann sich nicht wieder mit dir verbinden und erfährt nichts davon." }],
      },
      {
        id: "report",
        title: "Etwas melden",
        blocks: [
          {
            p: "Im selben Menü, bei einem Buch im Regal von Freunden und bei einer Ausleihe. Die Meldung geht an die Person, die Shelfmark betreibt, zusammen mit dem, was zu sehen war. Jede Meldung wird angeschaut. Was gegen diese Regeln verstösst, wird gelöscht, in schweren Fällen das ganze Konto.",
          },
          { p: "Du kannst auch an {email} schreiben." },
        ],
      },
    ],
  },
};

export const LEGAL: Record<Lang, LegalTexts> = { en, de };
