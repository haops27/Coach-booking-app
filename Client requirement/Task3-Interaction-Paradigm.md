# Task 3 – Interaction Paradigm

**Topic D4:** Group homecoming-travel planner for migrant factory workers before Tết
**Group:** New Folder

## 1. Introduction

An interaction model describes what happens between a person and a system. It also helps to locate where an interaction breaks down and why. The lecture separates two views of interaction. Norman's execution–evaluation cycle looks at it from the user's side. Abowd and Beale's interaction framework looks at the whole exchange between user and system. This section applies both models to one use case of the D4 application, in that order: first the user's own cycle, then the complete loop. Evidence about users comes from the group's stakeholder interview log (29 turns, 8 November 2026).

## 2. The Selected Use Case

**Use case:** *Submitting a seat request for a parent, two children and their luggage.*

### 2.1 Why This Use Case Is Notable

We chose this use case for three reasons.

First, it sits at the centre of the product. The D4 brief lists "reserve seats with a deposit" and "show prices, timetable and pick-up point" among the core functions. It also names parents travelling with young children as a target group.

Second, luggage was the most consistent concern in the interviews, and it came from both sides of the transaction. Lan, a mother of two, said that seating did not worry her; finding space for the bags did, and extra bags had to be negotiated privately with the driver. The coach owner, Sinh, said the same: seats are rarely the problem, the luggage hold is, and passengers settle extra bags with the driver on their own.

Third, price clarity is a matter of trust. Hương accepted that fares rise at Tết. What she feared was an unclear price that changes after booking, with extra fees added later.

Seats, luggage and price all meet in this one task. If the interaction fails here, the product fails at its main purpose.

### 2.2 Use Case Description

| Item | Description |
|---|---|
| Actor | Lan, 38, a factory worker travelling home with her two children |
| Goal | To secure places on a coach for herself, the children and their bags, at a price known in advance |
| Platform | Android application on a budget phone, Vietnamese interface (D4 brief) |
| Context of use | The brief states that the app is used mostly at night in a dormitory. Other workers describe evening use with a weak battery, unstable Wi-Fi and limited prepaid data. We assume Lan's situation is similar; this is a generalisation, not her own statement. |
| Interaction style | Mainly form fill-in (passengers, luggage), supported by menu selection (route, date, trip) |
| Precondition | The holiday dates are known. Workers usually learn them only one to two weeks before Tết. |

**Main flow**

1. Lan selects the route and travel date.
2. She chooses a trip from the list, which shows the fare, departure time and pick-up point.
3. She adds the passengers: one adult and two children.
4. She declares the luggage: number of bags and type of items.
5. She reviews the summary and the total price.
6. She sends the seat request.
7. The app reports that the request has been sent and is waiting for the coach operator to confirm.

**Scope.** The analysis covers one interaction cycle. It runs from forming the goal to reading the status after submission. The operator's confirmation and the deposit form a later cycle with a new intention, in the same way that the lecture's business-letter case study moves through several intentions. That later cycle is mentioned only where it affects the first one.

## 3. Norman's Execution–Evaluation Cycle

### 3.1 The Model

Norman describes interaction as seven steps. The user establishes a goal, forms an intention, specifies a sequence of actions and executes it. The user then perceives the new state of the system, interprets it and evaluates it against the goal. Steps 1–4 make up the execution phase and steps 5–7 the evaluation phase. The model's main strength is that it stays close to how people actually plan an action and check its result.

### 3.2 The Seven Steps Applied to the Use Case

| Step | Phase | What Lan does or thinks |
|---|---|---|
| 1. Establish the goal | Execution | "Get the children, the bags and myself home on the day the factory closes, without arguing about extra bags at the coach." The goal is stated in everyday terms and says nothing about the app. |
| 2. Form the intention | Execution | She decides to use the app to request seats on a trip leaving after her last shift, and to declare the children and the bags in advance rather than negotiate at departure. |
| 3. Specify the action sequence | Execution | She works out what to do: choose the route and date, pick a trip, add two children, enter the bags, check the total, send. This depends on her finding a recognisable place in the interface for each part of her goal. |
| 4. Execute the action | Execution | At night in the dormitory, she taps through the menus, fills in the form and presses "Send request". |
| 5. Perceive the system state | Evaluation | She notices that the screen has changed: a request code and a status message appear. |
| 6. Interpret the system state | Evaluation | She works out what the message means. Does she have seats? Have the bags been accepted? Is the price final? |
| 7. Evaluate the outcome | Evaluation | She compares the result with her goal. The request has been sent but not confirmed, so the goal is only partly met. Waiting for the operator's reply starts the next cycle. |

### 3.3 Gulfs of Execution and Evaluation

In Norman's model, problems show up as two gulfs.

**Gulf of execution.** This gulf is the gap between the actions the user has in mind and the actions the system allows. At present Lan handles luggage by having a quiet word with the driver. Sinh confirms that extra bags are agreed privately and that he rarely takes part. Suppose the app offered only a "number of tickets" field. Then no available action would match her intention to make sure the bags are accepted. She could complete the form without error, yet the part of her goal that matters most would not be expressed at all. A similar gap appears with the children: if the rules on children's seats are not visible, she cannot tell how to describe "one adult with two children". To narrow this gulf, the interface should treat people, seats and bags as separate items, matching the way she already thinks about the trip.

**Gulf of evaluation.** This gulf is the gap between the state the user expects and the way the system presents it. Lan expects to read "we have places". The real state is "request recorded; the operator has not yet checked it". A generic "Success" message would let her believe the goal had been reached. Workers already fear prices that change after booking. In that setting, mistaking a pending request for a confirmed booking is costly: Lan might tell her family a date that the operator later cannot honour. To narrow this gulf, the status must be worded explicitly and must show what is still pending.

## 4. Abowd and Beale's Interaction Framework

### 4.1 Components and Their Languages

The framework has four components, and each speaks its own language. The table shows what each language looks like in this use case.

| Component | Language in this use case |
|---|---|
| User (U) | Task language: going home with the children, bags of sticky rice and pickles, how much it will cost |
| Input (I) | The app's input language: menus for route, date and trip; form fields for passengers and luggage; the "Send request" button |
| System (S) | Core language: trip records, seat counts, the request record (passengers, luggage items, price) and its status values |
| Output (O) | Output language: the trip list, the summary screen, the request code, the status message and the price breakdown |

Interaction is a cycle of translations between these languages. User intentions are translated into actions at the interface. These actions are translated into changes of the system state. The new state is reflected in the output, and the user interprets it.

### 4.2 Translation Steps and Their Link to Norman's Cycle

| Translation | Direction | Norman's steps | Guiding question |
|---|---|---|
| Articulation | U → I | Steps 1–2 are expressed in the input language, giving step 3 | "How easy is it to translate a goal requirement into the input language?" |
| Performance | I → S | Step 4, as received and carried out by the system | "Can all system stimuli be articulated by user language?" |
| Presentation | S → O | No user step; the system displays the result of step 4 | "Can system output device provide a complete view of system state?" |
| Observation | O → U | Steps 5–7 | "Is information presented to user in a way that is easy to interpret?" |

The mapping follows the lecture. It also shows the main difference between the two models. Norman's cycle has no step for presentation, because the system's side of the exchange lies outside the user's view. The framework makes that side visible. This addresses the weakness of Norman's model noted in the lecture.

### 4.3 Problems at Each Translation Step

| Translation | Potential problems | Suggested remedy |
|---|---|---|
| **Articulation** (U → I) | The form has no field for luggage, or asks for weight in kilograms, which Lan is unlikely to know for a bag of sticky rice or a live chicken. The rule on children's seats is unclear, so she may enter three passengers with the wrong number of seats, or leave the children out. | Separate fields for people, seats and bags. Describe bags by count and type rather than weight. Use familiar field labels and short explanatory messages. |
| **Performance** (I → S) | On weak Wi-Fi or low prepaid data at night, the request may never reach the server. If Lan taps "Send" again, a duplicate request may be created. If the system stores only seats, it may accept a request even though the luggage hold is already full. This last risk is our inference: the coach owner identified luggage space as the bottleneck but said nothing about system behaviour. | Keep the request as a draft until the server acknowledges it, and ignore repeated taps. Record luggage as part of the request, so that the operator checks seats and luggage space together. |
| **Presentation** (S → O) | The output shows only "Success" or a request code, not a complete view of the state: seats pending, luggage pending, price. The total may also leave out the luggage fee, so the price "rises" later. This is the experience that made workers feel cheated in the past. | A summary screen that lists seats, luggage and each charge separately, each with its own status. Fees not yet known are labelled "to be confirmed" rather than left out. |
| **Observation** (O → U) | Tired, at night and on a small screen, Lan reads "Request sent" as "Booked" and tells her family the date. She may also be unsure what happens next, and whether or to whom she must pay. This matters because workers trust payments only to people they know. | A plain sentence stating what has and has not happened, for example: "Sent. The operator has not yet confirmed your seats or bags." Add the next step and who will contact her. Express status in words, not by colour alone. |

## 5. Conclusion

The two models show different sides of the same task. Norman's cycle exposes the points where Lan's own plan can fail. These are a gulf of execution around luggage and children, and a gulf of evaluation around the meaning of "sent". Abowd and Beale's framework shows that some failures start inside the system even when Lan acts correctly, such as a duplicate request or an incomplete total. A user-centred model alone would miss these. Both analyses point to the same conclusion. The application should treat luggage and price as full parts of the request, and it should report the state of that request honestly at every point.

