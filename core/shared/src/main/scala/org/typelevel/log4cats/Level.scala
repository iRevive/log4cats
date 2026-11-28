/*
 * Copyright 2018 Typelevel
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.typelevel.log4cats

sealed abstract class Level(val rank: Int)

object Level {
  case object Trace extends Level(0)
  case object Debug extends Level(10)
  case object Info extends Level(20)
  case object Warn extends Level(30)
  case object Error extends Level(40)
  case object Fatal extends Level(50)
}
